"""Execute request graphs through Dify's native Workflow and Chatflow pipelines."""

import io
import json
import os
from collections.abc import Generator
from contextlib import ExitStack
from uuid import NAMESPACE_URL, UUID, uuid4, uuid5

from flask import Response, current_app, jsonify, request, stream_with_context
from flask_restx import marshal
from pydantic import BaseModel, ValidationError
from sqlalchemy import or_, select

from configs import dify_config
from constants import AUDIO_EXTENSIONS
from core.app.apps.base_app_queue_manager import AppQueueManager
from core.app.entities.app_invoke_entities import InvokeFrom
from core.model_manager import ModelManager
from core.model_runtime.entities.model_entities import ModelType
from core.workflow.graph_engine.manager import GraphEngineManager
from core.workflow.graph_engine.command_channels.redis_channel import RedisChannel
from core.workflow.graph_engine.entities.commands import AbortCommand
from engine_run_context import EngineRunContext, EngineRunStream, engine_run_context
from model_quota import RunModelQuota, graph_owner_value, stop_key
from runtime_capacity import RunCapacity
from extensions.ext_database import db
from extensions.ext_redis import redis_client
from extensions.ext_storage import storage
from factories.variable_factory import (
    build_conversation_variable_from_mapping,
    build_environment_variable_from_mapping,
)
from fields.segment_fields import segment_fields
from knowledge_index_aliases import aliases_for_graph
from libs.datetime_utils import naive_utc_now
from libs.helper import compact_generate_response
from models.account import Tenant
from models.dataset import Dataset, Document
from models.model import App, Message, UploadFile
from models.workflow import Workflow, WorkflowType
from services.app_generate_service import AppGenerateService
from services.conversation_service import ConversationNotExistsError, ConversationService
from services.dataset_service import SegmentService
from services.errors.file import BlockedFileExtensionError, FileTooLargeError, UnsupportedFileTypeError
from services.errors.llm import InvokeRateLimitError
from services.file_service import FileService
from services.workflow_service import WorkflowService
from snapshot_bridge import APP_MODES, RunSnapshot, end_user_identity, get_end_user, stream_error

RUN_CAPACITY = int(os.getenv("AGENT_TRAINING_ENGINE_MAX_CONCURRENT", "4"))
RUN_SLOTS = RunCapacity(RUN_CAPACITY)
INVOKE_FROM = InvokeFrom.WEB_APP


class StopRequest(BaseModel):
    user: UUID
    task_id: UUID


def configured_workspace() -> str | None:
    try:
        return str(UUID(os.getenv("AGENT_TRAINING_ENGINE_WORKSPACE_ID", "")))
    except ValueError:
        return None


def workspace_knowledge_documents() -> Response:
    workspace = configured_workspace()
    if not workspace or not db.session.get(Tenant, workspace):
        return Response(status=503)
    try:
        cursor = request.args.get("after")
        after = str(UUID(cursor)) if cursor else None
        limit = min(max(int(request.args.get("limit", "10")), 1), 100)
    except ValueError:
        return Response(status=400)

    query = select(Document).join(Dataset, Dataset.id == Document.dataset_id).where(
        Document.tenant_id == workspace,
        or_(Document.data_source_info.is_(None), ~Document.data_source_info.contains('"atp_source_id"')),
    )
    if after:
        query = query.where(Document.id > after)
    rows = db.session.scalars(query.order_by(Document.id).limit(limit + 1)).all()
    documents = [
        {"datasetId": row.dataset_id, "documentId": row.id, "fileName": row.name, "sourceType": row.data_source_type}
        for row in rows[:limit]
    ]
    return jsonify(documents=documents, nextCursor=documents[-1]["documentId"] if len(rows) > limit else None)


def workspace_knowledge_original(dataset_id: UUID, document_id: UUID) -> Response:
    workspace = configured_workspace()
    if not workspace:
        return Response(status=503)
    document = workspace_document(workspace, dataset_id, document_id)
    if not document:
        return Response(status=404)
    if document.data_source_type != "upload_file":
        return Response(status=422)
    try:
        upload_id = str(UUID(document.data_source_info_dict.get("upload_file_id", "")))
    except (TypeError, ValueError, AttributeError):
        return Response(status=404)
    upload = db.session.scalar(select(UploadFile).where(UploadFile.tenant_id == workspace, UploadFile.id == upload_id))
    if not upload:
        return Response(status=404)
    if upload.size > 32 * 1024 * 1024:
        return Response(status=413)
    try:
        if not storage.exists(upload.key):
            return Response(status=404)
        source = storage.load(upload.key, stream=True)
    except FileNotFoundError:
        return Response(status=404)
    return Response(source, mimetype="application/octet-stream", headers={
        "Content-Length": str(upload.size),
        "X-Original-Mime-Type": upload.mime_type or "application/octet-stream",
    })


def workspace_document(workspace: str, dataset_id: UUID, document_id: UUID) -> Document | None:
    return db.session.scalar(select(Document).where(
        Document.tenant_id == workspace, Document.dataset_id == str(dataset_id), Document.id == str(document_id),
    ))


def workspace_knowledge_segments(dataset_id: UUID, document_id: UUID) -> Response:
    workspace = configured_workspace()
    if not workspace:
        return Response(status=503)
    document = workspace_document(workspace, dataset_id, document_id)
    if not document:
        return Response(status=404)
    try:
        page = max(int(request.args.get("page", "1")), 1)
        limit = min(max(int(request.args.get("limit", "20")), 1), 100)
    except ValueError:
        return Response(status=400)
    # 查看现有分段不需要调用嵌入模型，也不修改任何索引。
    segments, total = SegmentService.get_segments(
        document_id=str(document_id), tenant_id=workspace, page=page, limit=limit,
    )
    return jsonify(data=marshal(segments, segment_fields), total=total, page=page, limit=limit,
                   doc_form=document.doc_form, has_more=page * limit < total)


def scope_id(workspace: str, task_id: UUID, mode: str) -> str:
    return str(uuid5(NAMESPACE_URL, f"agent-training/{workspace}/{task_id}/{mode}"))


def scope_app(workspace: str, task_id: UUID, mode: str) -> App:
    # Dify's native conversation and tool code uses an app-shaped configuration.
    # Its ID here is a stable task scope. The App and Workflow objects stay transient.
    return App(
        id=scope_id(workspace, task_id, mode), tenant_id=workspace, mode=mode, name="Agent Training",
        enable_site=False, enable_api=False, status="normal",
    )


def graph_run(workspace: str, snapshot: RunSnapshot) -> EngineRunContext:
    graph = snapshot.graph.model_dump(exclude_none=True)
    WorkflowService().validate_graph_structure(graph)
    app = scope_app(workspace, snapshot.task_id, snapshot.mode)
    workflow = Workflow.new(
        tenant_id=workspace,
        app_id=app.id,
        type=WorkflowType.from_app_mode(snapshot.mode),
        version=Workflow.version_from_datetime(naive_utc_now()),
        graph=json.dumps(graph),
        features=json.dumps(snapshot.features),
        created_by=str(snapshot.user),
        environment_variables=[
            build_environment_variable_from_mapping(value) for value in snapshot.environment_variables
        ],
        conversation_variables=[
            build_conversation_variable_from_mapping(value) for value in snapshot.conversation_variables
        ],
        rag_pipeline_variables=[],
    )
    workflow.id = str(snapshot.run_id)
    quota = RunModelQuota(snapshot.run_id, snapshot.model_quota, redis_client) if snapshot.model_quota else None
    return EngineRunContext(app, workflow, aliases_for_graph(workspace, graph), quota=quota)


def user_run_key(workspace: str, user_id: UUID) -> str:
    return f"agent-training:graph-run:{workspace}:{user_id}"


def graph_running(user_id: UUID) -> Response:
    workspace = configured_workspace()
    return jsonify(running=bool(workspace and redis_client.exists(user_run_key(workspace, user_id))))


def runtime_capacity() -> Response:
    # 仅供内网观测，认证沿用 blueprint；多进程部署必须按 pid 分别采集。
    return jsonify(RUN_SLOTS.snapshot())


def stop_graph(task_id: UUID) -> Response:
    try:
        target = StopRequest.model_validate(request.get_json())
    except ValidationError:
        return Response(status=400)
    workspace = configured_workspace()
    if workspace:
        owner_key = AppQueueManager._generate_task_belong_cache_key(str(task_id))
        owner = redis_client.get(owner_key)
        for mode in APP_MODES:
            scope = scope_id(workspace, target.task_id, mode)
            _, user_id = end_user_identity(scope, target.task_id, target.user)
            if owner == f"end-user-{user_id}".encode():
                # 队列消费者会过早返回 STOPPED；只向真正的图引擎发送协作取消。
                # 直接发送使 Redis 故障返回非 2xx，Lab 才能重试持久化的停止意图。
                RedisChannel(redis_client, f"workflow:{task_id}:commands").send_command(
                    AbortCommand(reason="User requested stop")
                )
                # 停止请求可以落在其他 worker。让正在等待配额的模型调用也能观察到停止。
                redis_client.set(stop_key(task_id), "1", ex=int(dify_config.APP_MAX_EXECUTION_TIME) + 60)
                return jsonify(accepted=True), 202
    # 可能尚在启动，调用方不能把找不到归属当成停止成功。
    return jsonify(accepted=False), 404


def upload_graph_file() -> Response:
    request.max_content_length = 26 * 1024 * 1024
    workspace = configured_workspace()
    if not workspace or not db.session.get(Tenant, workspace):
        return Response(status=503)
    try:
        task_id = UUID(request.form.get("task_id", ""))
        user_id = UUID(request.form.get("user", ""))
    except ValueError:
        return Response(status=400)
    mode = request.form.get("mode", "")
    file = request.files.get("file")
    if mode not in APP_MODES or not file or not file.filename:
        return Response(status=400)
    user = get_end_user(scope_app(workspace, task_id, mode), task_id, user_id)
    db.session.expunge(user)
    db.session.commit()
    try:
        uploaded = FileService(db.engine).upload_file(
            filename=file.filename, content=file.read(), mimetype=file.mimetype, user=user,
        )
    except FileTooLargeError:
        return Response(status=413)
    except (BlockedFileExtensionError, UnsupportedFileTypeError, ValueError):
        return Response(status=400)
    return jsonify(id=uploaded.id)


class TextToSpeechRequest(BaseModel):
    user: UUID
    text: str


def text_to_audio() -> Response:
    try:
        payload = TextToSpeechRequest.model_validate(request.get_json())
    except ValidationError:
        return Response(status=400)
    text = payload.text.strip()
    if not text:
        return Response(status=400)

    workspace = configured_workspace()
    if not workspace or not db.session.get(Tenant, workspace):
        return Response(status=503)
    model = ModelManager().get_default_model_instance(tenant_id=workspace, model_type=ModelType.TTS)
    voices = model.get_tts_voices() if model else None
    voice = voices[0].get("value") if voices else None
    if not voice:
        return Response(status=503)

    audio = model.invoke_tts(content_text=text, user=str(payload.user), tenant_id=workspace, voice=voice)
    if isinstance(audio, Generator):
        audio = stream_with_context(audio)
    return Response(audio, mimetype="audio/mpeg")


def audio_to_text() -> Response:
    request.max_content_length = 26 * 1024 * 1024
    try:
        user_id = str(UUID(request.form.get("user", "")))
    except ValueError:
        return Response(status=400)
    file = request.files.get("file")
    if not file or file.mimetype not in {f"audio/{ext}" for ext in AUDIO_EXTENSIONS}:
        return Response(status=400)

    workspace = configured_workspace()
    if not workspace or not db.session.get(Tenant, workspace):
        return Response(status=503)
    model = ModelManager().get_default_model_instance(tenant_id=workspace, model_type=ModelType.SPEECH2TEXT)
    if model is None:
        return Response(status=503)
    # Match Dify's native audio service input convention for model plugins.
    buffer = io.BytesIO(file.read())
    buffer.name = "temp.mp3"
    return jsonify(text=model.invoke_speech2text(file=buffer, user=user_id))


def run_graph() -> Response:
    try:
        snapshot = RunSnapshot.model_validate(request.get_json())
    except ValidationError:
        return stream_error("invalid_snapshot", "工作流请求格式无效")
    if snapshot.mode == "advanced-chat" and not (snapshot.query or "").strip():
        return stream_error("invalid_snapshot", "聊天工作流需要输入问题")
    if request.path.endswith("/quota-v1/stream") and snapshot.model_quota is None:
        return stream_error("invalid_snapshot", "配额运行缺少模型策略")

    workspace = configured_workspace()
    if not workspace or not db.session.get(Tenant, workspace):
        return stream_error("runtime_workspace_unavailable", "配置的 Dify 工作区不存在")
    try:
        run = graph_run(workspace, snapshot)
    except (AttributeError, KeyError, TypeError, ValueError):
        return stream_error("invalid_snapshot", "图结构或节点配置无效")

    if not RUN_SLOTS.acquire(blocking=False):
        return stream_error("runtime_busy", "图引擎当前并发已满")
    lock_key = user_run_key(workspace, snapshot.user)
    _, end_user_id = end_user_identity(run.app.id, snapshot.task_id, snapshot.user)
    lock_value = graph_owner_value(snapshot, end_user_id)
    try:
        acquired = redis_client.set(lock_key, lock_value, nx=True, ex=int(dify_config.APP_MAX_EXECUTION_TIME) + 60)
    except Exception:
        RUN_SLOTS.release()
        raise
    if not acquired:
        RUN_SLOTS.release()
        return stream_error("workflow_running", "该学生已有工作流正在运行")

    def release():
        try:
            # 断开传输不等于执行资源已释放。等待本次原生 worker 退出再归还槽位。
            worker = run.lifecycle.worker
            if worker is not None and worker.is_alive():
                worker.join()
            # A stream from an older run cannot clear a newer run after expiry.
            redis_client.eval(
                "if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end",
                1, lock_key, lock_value,
            )
        finally:
            RUN_SLOTS.release()

    with ExitStack() as cleanup:
        cleanup.callback(release)
        try:
            response = start_generation(run, snapshot, cleanup)
        except Exception as error:
            current_app.logger.error("Agent Training graph run %s failed (%s)", snapshot.run_id, type(error).__name__)
            return stream_error("snapshot_run_failed", "Dify 无法启动工作流")
        response.response = EngineRunStream(response.response, cleanup.pop_all())
        return response


def start_generation(run: EngineRunContext, snapshot: RunSnapshot, cleanup: ExitStack) -> Response:
    user = get_end_user(run.app, snapshot.task_id, snapshot.user)
    try:
        if snapshot.conversation_id:
            ConversationService.get_conversation(run.app, str(snapshot.conversation_id), user)
    except ConversationNotExistsError:
        return stream_error("conversation_not_found", "该会话不属于当前任务和学生")
    if snapshot.parent_message_id and snapshot.parent_message_id.int:
        parent = db.session.get(Message, str(snapshot.parent_message_id))
        if not parent or parent.conversation_id != str(snapshot.conversation_id):
            return stream_error("message_not_found", "父消息不属于当前会话")
    if not owns_input_files(run.app.tenant_id, user.id, snapshot):
        return stream_error("file_not_found", "上传文件不属于当前任务和学生")
    # Native workers load EndUser and conversation records in their own sessions.
    db.session.expunge(user)
    db.session.commit()

    args = snapshot.model_dump(mode="json", include={
        "inputs", "query", "files", "conversation_id", "parent_message_id",
    }, exclude_none=True)
    args["workflow_id"] = run.workflow.id

    generation = None

    def close_generation():
        if generation is not None:
            generation.close()

    def stop_active_worker():
        if run.quota is not None:
            run.quota.closed.set()
        worker = run.lifecycle.worker
        if worker is not None and worker.is_alive():
            GraphEngineManager.send_stop_command(run.workflow.id)

    # 原生启动可能在 worker 开始后失败。逆序清理先停止，再关闭生成器和归还执行位。
    cleanup.callback(close_generation)
    cleanup.callback(stop_active_worker)
    try:
        with engine_run_context(run):
            generation = AppGenerateService.generate(run.app, user, args, INVOKE_FROM, streaming=True)
    except InvokeRateLimitError:
        return stream_error("runtime_busy", "图引擎当前并发已满")
    except ConversationNotExistsError:
        return stream_error("conversation_not_found", "该会话不属于当前任务和学生")
    except ValueError:
        return stream_error("invalid_snapshot", "工作流输入或配置无效")

    def stream():
        with engine_run_context(run):
            for chunk in generation:
                # STOPPED 表示已观察到原生终态，且运行线程已退出；HTTP 202 只确认发送。
                if chunk.startswith("data: "):
                    event = json.loads(chunk[6:])
                    if event.get("event") == "workflow_finished" and run.lifecycle.worker is not None:
                        run.lifecycle.worker.join()
                yield chunk

    return compact_generate_response(stream())


def owns_input_files(workspace: str, user_id: str, snapshot: RunSnapshot) -> bool:
    files = list(snapshot.files)
    for node in snapshot.graph.nodes:
        data = node.get("data") or {}
        if data.get("type") != "start":
            continue
        for variable in data.get("variables") or []:
            if variable.get("type") not in {"file", "file-list"}:
                continue
            value = snapshot.inputs.get(variable.get("variable"))
            if value:
                files.extend(value if isinstance(value, list) else [value])
    ids = set()
    for file in files:
        if not isinstance(file, dict) or file.get("transfer_method") not in {"remote_url", "local_file"}:
            return False
        if file["transfer_method"] == "local_file":
            try:
                ids.add(str(UUID(str(file.get("upload_file_id")))))
            except ValueError:
                return False
    if not ids:
        return True
    query = select(UploadFile.id).where(
        UploadFile.id.in_(ids), UploadFile.tenant_id == workspace, UploadFile.created_by == user_id,
    )
    return set(db.session.scalars(query)) == ids
