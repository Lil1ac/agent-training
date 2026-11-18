"""Materialize platform-owned model configuration through Dify credential services."""

import base64
from typing import Literal
from uuid import UUID

from flask import Response, jsonify, request
from pydantic import BaseModel, ConfigDict, Field, ValidationError, model_validator
from redis.exceptions import LockError
from sqlalchemy import select
from sqlalchemy.orm import Session

from core.model_runtime.entities.model_entities import ModelType
from core.model_runtime.errors.validate import CredentialsValidateFailedError
from core.model_runtime.utils.encoders import jsonable_encoder
from extensions.ext_database import db
from extensions.ext_redis import redis_client
from graph_engine_bridge import configured_workspace
from models.account import Tenant
from models.provider import ProviderCredential, ProviderModel, ProviderModelCredential
from services.model_provider_service import ModelProviderService

MODEL_TYPES = ("llm", "rerank", "text-embedding", "tts", "speech2text")


class CredentialCopy(BaseModel):
    model_config = ConfigDict(extra="forbid")
    id: UUID
    model_type: Literal["", "llm", "rerank", "text-embedding", "tts", "speech2text"] = ""
    model: str = Field(default="", max_length=255)
    active: bool = False
    deleted: bool = False
    credentials: dict[str, str | bool] = Field(default_factory=dict, repr=False)

    @model_validator(mode="after")
    def validate_scope(self):
        if bool(self.model_type) != bool(self.model) or (self.deleted and self.active):
            raise ValueError("Invalid model scope")
        if not self.deleted and not self.credentials:
            raise ValueError("Missing credential fields")
        return self


class ProviderCopy(BaseModel):
    model_config = ConfigDict(extra="forbid")
    provider: str = Field(min_length=1, max_length=255)
    revision: int = Field(ge=1)
    credentials: list[CredentialCopy] = Field(max_length=2048, repr=False)

    @model_validator(mode="after")
    def validate_uniqueness(self):
        ids = [c.id for c in self.credentials]
        active = [(c.model_type, c.model) for c in self.credentials if c.active]
        if len(ids) != len(set(ids)) or len(active) != len(set(active)):
            raise ValueError("Duplicate credential or active scope")
        if sum(not c.deleted for c in self.credentials) > 20:
            raise ValueError("Too many credentials")
        return self


def copy_name(credential_id: UUID) -> str:
    # Stable 26-character identity survives a lost response or rebuilt Dify workspace.
    return "atp_" + base64.urlsafe_b64encode(credential_id.bytes).decode().rstrip("=")


def model_definitions(service, workspace: str, provider: str | None = None) -> list[dict]:
    result = []
    for model_type in MODEL_TYPES:
        for group in service.get_models_by_model_type(workspace, model_type):
            if provider is not None and group.provider != provider:
                continue
            for model in group.models:
                value = jsonable_encoder(model)
                result.append({key: value[key] for key in
                               ("model", "model_type", "label", "model_properties", "features") if key in value}
                              | {"provider": group.provider})
    return result


def registry_definitions() -> Response:
    workspace = configured_workspace()
    if not workspace or not db.session.get(Tenant, workspace):
        return Response(status=503)
    try:
        service = ModelProviderService()
        models = model_definitions(service, workspace)
        providers = []
        for entry in service.get_provider_list(workspace):
            # Do not serialize custom_configuration, which may contain keys in older Dify versions.
            definition = jsonable_encoder({"provider": entry.provider, "label": entry.label,
                          "supported_model_types": entry.supported_model_types,
                          "provider_credential_schema": entry.provider_credential_schema,
                          "model_credential_schema": entry.model_credential_schema,
                          "models": [m for m in models if m["provider"] == entry.provider]})
            for schema_key in ("provider_credential_schema", "model_credential_schema"):
                for field in (definition.get(schema_key) or {}).get("credential_form_schemas", []):
                    if field.get("type") == "secret-input":
                        field.pop("default", None)
            with Session(db.engine) as session:
                count = 0
                for table in (ProviderCredential, ProviderModelCredential):
                    names = session.scalars(select(table.credential_name).where(
                        table.tenant_id == workspace, table.provider_name == entry.provider))
                    count += sum(not (name or "").startswith("atp_") for name in names)
                definition["legacyCredentialCount"] = count
            providers.append(definition)
        return jsonify(providers=providers)
    except Exception:
        return Response(status=502)


def find_copy(workspace: str, provider: str, entry: CredentialCopy) -> str | None:
    table = ProviderModelCredential if entry.model else ProviderCredential
    query = select(table.id).where(table.tenant_id == workspace, table.provider_name == provider,
                                   table.credential_name == copy_name(entry.id))
    if entry.model:
        query = query.where(table.model_name == entry.model,
                            table.model_type == ModelType.value_of(entry.model_type).to_origin_model_type())
    # A fresh session observes service commits from previous timed-out attempts.
    with Session(db.engine) as session:
        return session.scalar(query)


def apply_credential(service, workspace: str, provider: str, entry: CredentialCopy) -> str:
    credential_id = find_copy(workspace, provider, entry)
    name = copy_name(entry.id)
    if entry.model:
        if credential_id:
            service.update_model_credential(workspace, provider, entry.model_type, entry.model,
                                            entry.credentials, credential_id, name)
        else:
            service.create_model_credential(workspace, provider, entry.model_type, entry.model, entry.credentials, name)
    elif credential_id:
        service.update_provider_credential(workspace, provider, entry.credentials, credential_id, name)
    else:
        service.create_provider_credential(workspace, provider, entry.credentials, name)
    credential_id = credential_id or find_copy(workspace, provider, entry)
    if not credential_id:
        raise ValueError("Missing runtime credential copy")
    return str(credential_id)


def synchronize_provider(source_id: UUID) -> Response:
    workspace = configured_workspace()
    if not workspace or not db.session.get(Tenant, workspace):
        return Response(status=503)
    try:
        payload = ProviderCopy.model_validate(request.get_json())
    except (ValidationError, ValueError):
        return Response(status=400)
    lock = redis_client.lock(f"agent-training:model-copy:{workspace}:{payload.provider}", timeout=300, blocking_timeout=0)
    acquired = False
    try:
        acquired = lock.acquire(blocking=False)
        if not acquired:
            return Response(status=409)
        version_key = f"agent-training:model-copy-version:{workspace}:{source_id}"
        if payload.revision < int(redis_client.get(version_key) or 0):
            return Response(status=409)
        # Fence older revisions before changes. Equal revisions can repair partial failures.
        redis_client.set(version_key, payload.revision)
        service = ModelProviderService()
        if not any(p.provider == payload.provider for p in service.get_provider_list(workspace)):
            return Response(status=400)
        copies = {}
        for entry in payload.credentials:
            if not entry.deleted:
                lock.extend(300, replace_ttl=True)
                copies[entry.id] = apply_credential(service, workspace, payload.provider, entry)
        # Prepare replacements and activate them before deleting previous credentials.
        for entry in payload.credentials:
            if not entry.active:
                continue
            lock.extend(300, replace_ttl=True)
            if entry.model:
                # Dify rejects re-adding the already-active credential. Only restore a missing model registration.
                with Session(db.engine) as session:
                    registered = session.scalar(select(ProviderModel.id).where(
                        ProviderModel.tenant_id == workspace, ProviderModel.provider_name == payload.provider,
                        ProviderModel.model_name == entry.model,
                        ProviderModel.model_type == ModelType.value_of(entry.model_type).to_origin_model_type()))
                if not registered:
                    service.add_model_credential_to_model_list(workspace, payload.provider, entry.model_type, entry.model, copies[entry.id])
                service.switch_active_custom_model_credential(workspace, payload.provider, entry.model_type, entry.model, copies[entry.id])
            else:
                service.switch_active_provider_credential(workspace, payload.provider, copies[entry.id])
        for entry in payload.credentials:
            if not entry.deleted:
                continue
            lock.extend(300, replace_ttl=True)
            existing = find_copy(workspace, payload.provider, entry)
            if existing and entry.model:
                service.remove_model_credential(workspace, payload.provider, entry.model_type, entry.model, str(existing))
            elif existing:
                service.remove_provider_credential(workspace, payload.provider, str(existing))
        models = model_definitions(service, workspace, payload.provider)
        lock.extend(300, replace_ttl=True)
        return jsonify(revision=payload.revision, models=models)
    except (CredentialsValidateFailedError, ValueError):
        return Response(status=400)
    except LockError:
        return Response(status=409)
    except Exception:
        # Plugin and validation errors may contain secrets; only return a fixed status.
        return Response(status=502)
    finally:
        if acquired:
            try:
                lock.release()
            except LockError:
                pass
