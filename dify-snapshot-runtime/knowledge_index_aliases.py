"""执行前解析平台知识库的当前副本，检索后还原公开编号。"""
from typing import Any
from uuid import UUID
from pydantic import BaseModel, Field
from sqlalchemy import select
from engine_run_context import runtime_dataset_aliases
from extensions.ext_database import db
from models.dataset import Dataset, Document


class DatasetAlias(BaseModel):
    index_id: UUID
    source_name: str
    documents: dict[str, str]
    document_names: dict[str, str] = Field(default_factory=dict)
    segments: dict[str, str] = Field(default_factory=dict)


def aliases_for_graph(workspace: str, graph: dict[str, Any]) -> dict[str, DatasetAlias]:
    ids = {value for node in graph.get("nodes", [])
           if isinstance(node.get("data"), dict) and node["data"].get("type") == "knowledge-retrieval"
           for value in (node["data"].get("dataset_ids") or []) if isinstance(value, str)}
    if not ids:
        return {}
    from knowledge_copy_bridge import receipt_table, receipt, MARKER
    receipt_table()
    result = {}
    for source in ids:
        saved = receipt(workspace, "dataset", UUID(source))
        target = db.session.get(Dataset, str(saved["runtime_id"])) if saved and not saved["deleted"] else None
        if not target or target.tenant_id != workspace or not (target.description or "").startswith(f"{MARKER}{source}]"):
            raise ValueError("Knowledge runtime copy unavailable; rebuild it from the platform")
        documents = db.session.scalars(select(Document).where(Document.dataset_id == target.id)).all()
        result[source] = DatasetAlias(index_id=UUID(target.id), source_name=target.description.split("\n", 1)[-1],
                documents={d.id: d.data_source_info_dict["atp_source_id"] for d in documents if d.data_source_info_dict.get("atp_source_id")},
                document_names={d.id: d.name for d in documents},
                segments={key: value for d in documents for key, value in d.data_source_info_dict.get("atp_segment_ids", {}).items()})
    return result


def resolve_knowledge_config(node_data):
    aliases = runtime_dataset_aliases()
    effective = node_data.model_dump()
    effective["dataset_ids"] = list(dict.fromkeys(str(aliases[source].index_id) for source in node_data.dataset_ids))
    return type(node_data).model_validate(effective)


def restore_retrieval_sources(results):
    by_index = {str(alias.index_id): (source, alias) for source, alias in runtime_dataset_aliases().items()}
    for result in results:
        metadata = result.get("metadata", {})
        origin = by_index.get(metadata.get("dataset_id"))
        if not origin:
            continue
        source, alias = origin
        metadata["dataset_id"] = source
        metadata["dataset_name"] = alias.source_name
        if metadata.get("segment_id") in alias.segments:
            metadata["segment_id"] = alias.segments[metadata["segment_id"]]
        document = metadata.get("document_id")
        if document in alias.document_names:
            metadata["document_name"] = alias.document_names[document]
        if document in alias.documents:
            metadata["document_id"] = alias.documents[document]
