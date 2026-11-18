"""Request schema, authorization and user scope for the private Dify engine API."""

import hmac
import json
import os
from typing import Any, Literal
from uuid import NAMESPACE_URL, UUID, uuid5

from flask import Blueprint, Response, abort, request
from pydantic import BaseModel, Field
from model_quota import QuotaPolicy
from sqlalchemy.dialects.postgresql import insert
from core.app.entities.app_invoke_entities import InvokeFrom
from extensions.ext_database import db
from models.model import App, EndUser

blueprint = Blueprint("agent_training_snapshots", __name__, url_prefix="/internal/agent-training/v1")
APP_MODES = ("workflow", "advanced-chat")
INVOKE_FROM = InvokeFrom.WEB_APP


class Graph(BaseModel):
    nodes: list[dict[str, Any]] = Field(min_length=1)
    edges: list[dict[str, Any]]
    viewport: dict[str, Any] | None = None


class RunSnapshot(BaseModel):
    run_id: UUID
    task_id: UUID
    user: UUID
    mode: Literal["workflow", "advanced-chat"]
    graph: Graph
    model_quota: QuotaPolicy | None = None
    features: dict[str, Any] = Field(default_factory=dict)
    environment_variables: list[dict[str, Any]] = Field(default_factory=list)
    conversation_variables: list[dict[str, Any]] = Field(default_factory=list)
    inputs: dict[str, Any] = Field(default_factory=dict)
    files: list[dict[str, Any]] = Field(default_factory=list)
    query: str | None = None
    conversation_id: UUID | None = None
    parent_message_id: UUID | None = None


def stream_error(code: str, message: str) -> Response:
    event = json.dumps({"event": "error", "code": code, "message": message})
    return Response(f"data: {event}\n\n", mimetype="text/event-stream")


def end_user_identity(scope: str, task_id: UUID, user_id: UUID) -> tuple[str, str]:
    session_id = f"agent-training:{task_id}:{user_id}"
    return session_id, str(uuid5(NAMESPACE_URL, f"{scope}/{session_id}"))


def get_end_user(app: App, task_id: UUID, user_id: UUID) -> EndUser:
    # A dedicated namespace gives concurrent first requests the same identity across API workers.
    session_id, end_user_id = end_user_identity(app.id, task_id, user_id)
    db.session.execute(
        insert(EndUser)
        .values(
            id=end_user_id, tenant_id=app.tenant_id, app_id=app.id, type=INVOKE_FROM,
            _is_anonymous=False, session_id=session_id, external_user_id=str(user_id),
        )
        .on_conflict_do_nothing(index_elements=[EndUser.id])
    )
    return db.session.get_one(EndUser, end_user_id)


@blueprint.before_request
def authenticate_runtime_request() -> None:
    token = os.getenv("AGENT_TRAINING_SNAPSHOT_TOKEN", "")
    authorization = request.headers.get("Authorization", "")
    if not token or not hmac.compare_digest(authorization.encode(), f"Bearer {token}".encode()):
        abort(401)
    request.max_content_length = 4 * 1024 * 1024
