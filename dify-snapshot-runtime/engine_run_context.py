"""Request-scoped graph and configuration used by Dify's native workers."""

from collections.abc import Iterable, Iterator
from contextlib import ExitStack, contextmanager
from contextvars import ContextVar
from dataclasses import dataclass, field
from typing import TYPE_CHECKING
from threading import Thread


@dataclass
class EngineRunLifecycle:
    # 控制 ID 在启动线程前确定，停止和断流清理不依赖首个 SSE。
    worker: Thread | None = None


class EngineRunStream:
    """Keep run cleanup attached to the WSGI stream, even before the first event."""

    def __init__(self, body: Iterable[str | bytes], cleanup: ExitStack):
        self._body = body
        self._cleanup = cleanup
        self._closed = False

    def __iter__(self) -> Iterator[str | bytes]:
        return iter(self._body)

    def close(self) -> None:
        if self._closed:
            return
        self._closed = True
        try:
            close_body = getattr(self._body, "close", None)
            if close_body is not None:
                close_body()
        finally:
            # Werkzeug 先关闭响应体，关闭失败会跳过 call_on_close 回调。
            self._cleanup.close()


if TYPE_CHECKING:
    from model_quota import RunModelQuota
    from knowledge_index_aliases import DatasetAlias
    from models.model import App
    from models.workflow import Workflow


@dataclass(frozen=True)
class EngineRunContext:
    app: "App"
    workflow: "Workflow"
    dataset_aliases: dict[str, "DatasetAlias"] = field(default_factory=dict)
    lifecycle: EngineRunLifecycle = field(default_factory=EngineRunLifecycle)
    quota: "RunModelQuota | None" = None


_active_run: ContextVar[EngineRunContext | None] = ContextVar("agent_training_engine_run", default=None)


@contextmanager
def engine_run_context(run: EngineRunContext):
    token = _active_run.set(run)
    try:
        yield
    finally:
        _active_run.reset(token)


def runtime_app(app_id: str):
    run = _active_run.get()
    return run.app if run and run.app.id == app_id else None


def runtime_workflow(app_id: str, workflow_id: str | None):
    run = _active_run.get()
    return run.workflow if run and run.app.id == app_id and run.workflow.id == workflow_id else None


def runtime_dataset_aliases():
    run = _active_run.get()
    return run.dataset_aliases if run else {}


def runtime_model_quota():
    run = _active_run.get()
    return run.quota if run else None


def prepare_runtime_task(entity):
    run = _active_run.get()
    if run and run.app.id == entity.app_config.app_id and run.workflow.id == entity.app_config.workflow_id:
        entity.task_id = run.workflow.id


def register_runtime_worker(entity, worker):
    run = _active_run.get()
    if run and entity.task_id == run.workflow.id:
        run.lifecycle.worker = worker
