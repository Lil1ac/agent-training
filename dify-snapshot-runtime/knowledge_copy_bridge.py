"""将平台资料物化为 Dify 副本；固定主键、持久版本栅栏与索引补投互相独立。"""
import base64
import hashlib
import json
from uuid import UUID, NAMESPACE_URL, uuid5

from flask import Response, g, jsonify, request
from sqlalchemy import select, text

from extensions.ext_database import db
from extensions.ext_redis import redis_client
from knowledge_copy_indexing import KnowledgeCopyBusy, dataset_lock, index_knowledge_copy
from models.account import Account, Tenant, TenantAccountJoin
from models.dataset import Dataset, Document
from models.model import UploadFile
from services.dataset_service import DatasetService, DocumentService
from services.entities.knowledge_entities.knowledge_entities import KnowledgeConfig, RetrievalModel
from services.file_service import FileService

MARKER = "[atp-knowledge:"


def copy_id(workspace, kind, source_id, generation=1):
    suffix = "" if generation == 1 else f"/generation/{generation}"
    return str(uuid5(NAMESPACE_URL, f"agent-training/knowledge-copy/v1/{workspace}/{kind}/{source_id}{suffix}"))


def context():
    from graph_engine_bridge import configured_workspace
    workspace = configured_workspace()
    tenant = db.session.get(Tenant, workspace) if workspace else None
    if not tenant:
        raise ValueError("Workspace unavailable")
    account_id = db.session.scalar(select(TenantAccountJoin.account_id).where(
        TenantAccountJoin.tenant_id == workspace, TenantAccountJoin.role == "owner"))
    account = db.session.get(Account, account_id) if account_id else None
    if not account:
        raise ValueError("Workspace owner unavailable")
    account.current_tenant = tenant
    # 此入口已由统一私有 Bearer 鉴权；原生 Dataset 服务需要请求内的工作区账户上下文。
    g._login_user = account
    return workspace, account


def receipt_table():
    with db.engine.begin() as connection:
        connection.execute(text("""CREATE TABLE IF NOT EXISTS agent_training_knowledge_copy (
            workspace UUID NOT NULL, kind VARCHAR(16) NOT NULL, source_id UUID NOT NULL,
            revision BIGINT NOT NULL, deleted BOOLEAN NOT NULL, runtime_id UUID NOT NULL,
            PRIMARY KEY(workspace,kind,source_id))"""))
        connection.execute(text("ALTER TABLE agent_training_knowledge_copy ADD COLUMN IF NOT EXISTS generation BIGINT NOT NULL DEFAULT 1"))


def receipt(workspace, kind, source):
    with db.engine.connect() as connection:
        return connection.execute(text("""SELECT * FROM agent_training_knowledge_copy
            WHERE workspace=:workspace AND kind=:kind AND source_id=:source"""),
            {"workspace": workspace, "kind": kind, "source": str(source)}).mappings().first()


def fence(workspace, kind, source, revision, deleted, runtime_id, generation=1):
    previous = receipt(workspace, kind, source)
    if previous and (previous["generation"] > generation or (previous["generation"] == generation and (
            previous["revision"] > revision or (previous["deleted"] and not deleted)
            or str(previous["runtime_id"]) != runtime_id))):
        raise KnowledgeCopyBusy()
    with db.engine.begin() as connection:
        connection.execute(text("""INSERT INTO agent_training_knowledge_copy
            (workspace,kind,source_id,revision,deleted,runtime_id,generation) VALUES (:w,:k,:s,:r,:d,:i,:g)
            ON CONFLICT(workspace,kind,source_id) DO UPDATE SET revision=excluded.revision,
                deleted=excluded.deleted,runtime_id=excluded.runtime_id,generation=excluded.generation"""),
            {"w": workspace, "k": kind, "s": str(source), "r": revision, "d": deleted, "i": runtime_id, "g": generation})
    return previous


def payload():
    data = request.get_json()
    if not isinstance(data, dict) or type(data.get("revision")) is not int or data["revision"] < 1:
        raise ValueError("Invalid revision")
    if type(data.get("deleted", False)) is not bool:
        raise ValueError("Invalid tombstone")
    generation = data.get("generation", 1)
    if type(generation) is not int or generation < 1:
        raise ValueError("Invalid generation")
    data["generation"] = generation
    return data


def remove_dataset_copy(workspace, source_id, generation, account):
    dataset = db.session.get(Dataset, copy_id(workspace, "dataset", source_id, generation))
    if not dataset:
        return
    if dataset.tenant_id != workspace or not (dataset.description or "").startswith(f"{MARKER}{source_id}]"):
        raise ValueError("Unexpected runtime resource")
    DatasetService.delete_dataset(dataset.id, account)


def sync_dataset(source_id: UUID):
    try:
        workspace, account = context()
        receipt_table()
        data = payload()
        generation, deleted = data["generation"], data.get("deleted", False)
        runtime_id = copy_id(workspace, "dataset", source_id, generation)
        with dataset_lock(workspace, source_id):
            fence(workspace, "dataset", source_id, data["revision"], deleted, runtime_id, generation)
            if deleted:
                for older in range(1, generation + 1):
                    remove_dataset_copy(workspace, source_id, older, account)
                return jsonify(runtime_id=runtime_id, status="DELETED")
            dataset = db.session.get(Dataset, runtime_id)
            if dataset and (dataset.tenant_id != workspace or not (dataset.description or "").startswith(f"{MARKER}{source_id}]")):
                raise ValueError("Unexpected runtime resource")
            if not dataset:
                configuration = data["configuration"]
                if configuration["indexing_technique"] == "high_quality" and not (
                        configuration.get("embedding_model") and configuration.get("embedding_model_provider")):
                    raise ValueError("An explicit platform embedding binding is required")
                dataset = DatasetService.create_empty_dataset(
                    tenant_id=workspace, name=f"atp-kb-{source_id.hex}-g{generation}",
                    description=f"{MARKER}{source_id}]\n{configuration['name']}",
                    indexing_technique=configuration["indexing_technique"],
                    account=account, permission="only_me", provider="vendor",
                    embedding_model_provider=configuration.get("embedding_model_provider"),
                    embedding_model_name=configuration.get("embedding_model"),
                    retrieval_model=RetrievalModel.model_validate(configuration["retrieval_model"]),
                    private_dataset_id=runtime_id)
            # 删除任务仍按旧编号执行，不能误删新一代副本；重试重复清理也安全。
            for older in range(1, generation):
                remove_dataset_copy(workspace, source_id, older, account)
            return jsonify(runtime_id=runtime_id, status="READY")
    except KnowledgeCopyBusy:
        return Response(status=409)
    except (ValueError, KeyError, TypeError):
        db.session.rollback()
        return Response(status=400)
    except Exception:
        db.session.rollback()
        return Response(status=502)


def enqueue(document):
    if document.indexing_status not in ("completed", "error"):
        # 这里只限流投递，不把 Redis 标记当作持久成功回执；worker 对重复消息有数据库互斥。
        key = f"atp-knowledge-dispatch:{document.id}"
        if redis_client.set(key, "1", nx=True, ex=30):
            try:
                index_knowledge_copy.delay(document.id)
            except Exception:
                redis_client.delete(key)
                raise


def document_result(document):
    enqueue(document)
    status = "READY" if document.indexing_status == "completed" else "FAILED" if document.indexing_status == "error" else "INDEXING"
    return jsonify(runtime_id=document.id, status=status)


def current_document(workspace, source_id, document_id):
    saved = receipt(workspace, "document", document_id)
    parent = receipt(workspace, "dataset", source_id)
    if not saved or not parent or saved["deleted"] or parent["deleted"] or saved["generation"] != parent["generation"]:
        return None
    document = db.session.get(Document, str(saved["runtime_id"]))
    if not document or document.tenant_id != workspace or document.dataset_id != str(parent["runtime_id"]):
        return None
    if document.data_source_info_dict.get("atp_dataset_id") != str(source_id):
        return None
    return document


def remove_file_copy(workspace, document_id, generation):
    file_id = copy_id(workspace, "file", document_id, generation)
    upload = db.session.get(UploadFile, file_id)
    if upload and upload.tenant_id != workspace:
        raise ValueError("File scope mismatch")
    FileService(db.engine).delete_file(file_id)


def sync_document(source_id: UUID, document_id: UUID):
    try:
        request.max_content_length = 64 * 1024 * 1024
        workspace, account = context()
        receipt_table()
        if request.method == "GET":
            document = current_document(workspace, source_id, document_id)
            return document_result(document) if document else Response(status=404)
        data = payload()
        generation, deleted = data["generation"], data.get("deleted", False)
        runtime_id = copy_id(workspace, "document", document_id, generation)
        with dataset_lock(workspace, source_id):
            parent = receipt(workspace, "dataset", source_id)
            if not parent or (not deleted and (parent["deleted"] or parent["generation"] != generation)):
                raise KnowledgeCopyBusy()
            fence(workspace, "document", document_id, data["revision"], deleted, runtime_id, generation)
            dataset_id = copy_id(workspace, "dataset", source_id, generation)
            document = db.session.get(Document, runtime_id)
            if document and (document.tenant_id != workspace or document.dataset_id != dataset_id):
                raise ValueError("Document scope mismatch")
            if deleted:
                for older in range(1, generation + 1):
                    old_document = db.session.get(Document, copy_id(workspace, "document", document_id, older))
                    if old_document and not parent["deleted"]:
                        DocumentService.delete_document(old_document)
                    remove_file_copy(workspace, document_id, older)
                return jsonify(runtime_id=runtime_id, status="DELETED")
            config, digest = data["configuration"], data["sha256"]
            platform_content = data.get("platform_content")
            if platform_content is not None:
                from knowledge_content_bridge import validate_content
                validate_content(platform_content, config.get("doc_form", "text_model"))
            # 同一代副本必须对应同一份平台内容；修改正文需要新的 generation。
            immutable = config if platform_content is None else {"configuration": config, "platform_content": platform_content}
            config_hash = hashlib.sha256(json.dumps(immutable, sort_keys=True).encode()).hexdigest()
            for older in range(1, generation):
                remove_file_copy(workspace, document_id, older)
            if document:
                info = document.data_source_info_dict
                if info.get("atp_platform_content") is None and platform_content is not None and platform_content == info.get("atp_parsed_content"):
                    # 首次解析已回存的平台在同代重试时会携带相同结果；允许确认，不允许修改。
                    config_hash = hashlib.sha256(json.dumps(config, sort_keys=True).encode()).hexdigest()
                if info.get("atp_source_id") != str(document_id) or info.get("atp_sha256") != digest or info.get("atp_config_hash") != config_hash:
                    raise ValueError("Immutable document changed")
                if document.indexing_status == "error" and data["revision"] > info.get("atp_revision", 1):
                    document.indexing_status = "waiting"
                    document.error = None
                    document.data_source_info = json.dumps({**info, "atp_revision": data["revision"]})
                    db.session.commit()
                return document_result(document)
            dataset = db.session.get(Dataset, dataset_id)
            if not dataset or dataset.tenant_id != workspace:
                raise ValueError("Missing runtime dataset")
            contents = base64.b64decode(data["content"], validate=True)
            if not contents or len(contents) > 10 * 1024 * 1024 or hashlib.sha256(contents).hexdigest() != digest:
                raise ValueError("Invalid original")
            file_id = copy_id(workspace, "file", document_id, generation)
            upload = db.session.get(UploadFile, file_id)
            if upload and (upload.tenant_id != workspace or upload.hash != hashlib.sha3_256(contents).hexdigest()):
                raise ValueError("Unexpected source file")
            if not upload:
                upload = FileService(db.engine).upload_file(filename=data["filename"], content=contents,
                    mimetype=data.get("mime_type", "application/octet-stream"), user=account, source="datasets", private_file_id=file_id)
            config = dict(config)
            config.update(duplicate=False, data_source={"info_list": {"data_source_type": "upload_file", "file_info_list": {"file_ids": [upload.id]}}})
            knowledge = KnowledgeConfig.model_validate(config)
            DocumentService.document_create_args_validate(knowledge)
            documents, _ = DocumentService.save_document_with_dataset_id(dataset, knowledge, account,
                created_from="api", private_document_id=runtime_id,
                private_source_info={"atp_source_id": str(document_id), "atp_dataset_id": str(source_id),
                    "atp_sha256": digest, "atp_config_hash": config_hash, "atp_revision": data["revision"], "atp_generation": generation,
                    "atp_platform_content": platform_content},
                private_defer_indexing=True)
            return document_result(documents[0])
    except KnowledgeCopyBusy:
        return Response(status=409)
    except (ValueError, KeyError, TypeError):
        db.session.rollback()
        return Response(status=400)
    except Exception:
        db.session.rollback()
        return Response(status=502)


def copy_segments(source_id: UUID, document_id: UUID):
    """公开编号不变，预览仅访问当前代次的文档。"""
    from graph_engine_bridge import workspace_knowledge_segments
    workspace, _ = context()
    receipt_table()
    document = current_document(workspace, source_id, document_id)
    if not document:
        return Response(status=404)
    return workspace_knowledge_segments(UUID(document.dataset_id), UUID(document.id))
