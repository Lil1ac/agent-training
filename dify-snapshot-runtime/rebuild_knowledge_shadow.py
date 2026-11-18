"""Rebuild plain-text Dify knowledge indexes without writing to the source datasets."""

import base64
import hashlib
import json
import os
from concurrent.futures import ThreadPoolExecutor
from copy import deepcopy
from uuid import NAMESPACE_URL, uuid5

from sqlalchemy import select

from app import app
from core.indexing_runner import IndexingRunner
from extensions.ext_database import db
from extensions.ext_storage import storage
from graph_engine_bridge import configured_workspace
from models.account import Account
from models.dataset import ChildChunk, Dataset, DatasetMetadata, DatasetProcessRule, Document, DocumentSegment
from models.model import UploadFile
from services.dataset_service import DatasetCollectionBindingService, DatasetService
from services.entities.knowledge_entities.knowledge_entities import RetrievalModel
from services.file_service import FileService

SHADOW_MARKER = "[agent-training-knowledge-shadow:"
PROVIDER = "langgenius/tongyi/tongyi"
EMBEDDING = "text-embedding-v2"
RERANKER = "gte-rerank-v2"
RECALL_TOP_K = 20


def derived_id(target_id, kind, source_id):
    return str(uuid5(NAMESPACE_URL, f"agent-training/knowledge/{target_id}/{kind}/{source_id}"))


def read_source(workspace, source_id, archived_hashes):
    source = db.session.get(Dataset, source_id)
    if not source or source.tenant_id != workspace or source.permission != "only_me":
        raise ValueError("Source must be a private dataset in the execution workspace")
    if source.indexing_technique != "high_quality" or source.is_multimodal or source.provider != "vendor":
        raise ValueError("Only native high-quality text datasets are supported")
    if db.session.scalar(select(DatasetMetadata.id).where(DatasetMetadata.dataset_id == source.id).limit(1)):
        raise ValueError("Source uses custom metadata definitions that need a separate migration")
    documents = db.session.scalars(select(Document).where(Document.dataset_id == source.id)
                                  .order_by(Document.position)).all()
    if not documents or {doc.id for doc in documents} != set(archived_hashes):
        raise ValueError("Platform archive must cover every source document")
    inputs = []
    for doc in documents:
        if (doc.tenant_id != workspace or doc.doc_form != "text_model" or doc.data_source_type != "upload_file"
                or doc.indexing_status != "completed" or doc.archived or not doc.enabled):
            raise ValueError("Source contains a document requiring a separate migration")
        if db.session.scalar(select(ChildChunk.id).where(ChildChunk.document_id == doc.id).limit(1)):
            raise ValueError("Source contains parent-child segments")
        upload = db.session.get(UploadFile, doc.data_source_info_dict["upload_file_id"])
        if not upload or upload.tenant_id != workspace:
            raise ValueError("Source original is missing from the workspace")
        contents = storage.load(upload.key)
        if hashlib.sha256(contents).hexdigest() != archived_hashes[doc.id]:
            raise ValueError("Source original does not match the platform archive")
        segments = db.session.scalars(select(DocumentSegment).where(
            DocumentSegment.dataset_id == source.id, DocumentSegment.document_id == doc.id,
        ).order_by(DocumentSegment.position)).all()
        if not segments or any(not s.enabled or s.status != "completed" for s in segments):
            raise ValueError("Source contains a disabled or unfinished segment")
        inputs.append((doc, upload, contents, segments))
    return source, inputs


def target_dataset(source, owner, recall_top_k, reranker):
    suffix = f" [Tongyi shadow {source.id[:8]}]"
    name = source.name[:255 - len(suffix)] + suffix
    marker = f"{SHADOW_MARKER}{source.id}]"
    retrieval = deepcopy(source.retrieval_model or {})
    # The legacy sources contain short chunks. Combine term and vector recall before node reranking.
    retrieval["search_method"] = "hybrid_search"
    retrieval["top_k"] = max(retrieval.get("top_k") or 0, recall_top_k)
    if retrieval.get("reranking_enable"):
        retrieval["reranking_mode"] = "reranking_model"
        retrieval["reranking_model"] = {"reranking_provider_name": PROVIDER, "reranking_model_name": reranker}
    retrieval = RetrievalModel.model_validate(retrieval)
    current = db.session.scalar(select(Dataset).where(Dataset.tenant_id == source.tenant_id, Dataset.name == name))
    if current:
        if (not current.description or not current.description.startswith(marker)
                or current.embedding_model_provider != PROVIDER or current.embedding_model != EMBEDDING
                or current.permission != source.permission or current.created_by != source.created_by
                or (source.index_struct and current.index_struct == source.index_struct)):
            raise ValueError("Existing target is not the expected shadow dataset")
        if current.retrieval_model != retrieval.model_dump():
            if retrieval.reranking_enable:
                DatasetService.check_reranking_model_setting(source.tenant_id, PROVIDER, reranker)
            current.retrieval_model = retrieval.model_dump()
            db.session.commit()
        return current
    target = DatasetService.create_empty_dataset(
        tenant_id=source.tenant_id, name=name, description=f"{marker}\n{source.description or ''}",
        indexing_technique="high_quality", account=owner, permission=source.permission,
        embedding_model_provider=PROVIDER, embedding_model_name=EMBEDDING,
        retrieval_model=retrieval,
    )
    target.collection_binding_id = DatasetCollectionBindingService.get_dataset_collection_binding(
        PROVIDER, EMBEDDING,
    ).id
    target.data_source_type = source.data_source_type
    target.chunk_structure = source.chunk_structure
    target.built_in_field_enabled = source.built_in_field_enabled
    target.keyword_number = source.keyword_number
    # Candidates are for internal workflow execution. The original knowledge API keeps its original IDs.
    target.enable_api = False
    db.session.commit()
    return target


def copy_document(target, original, original_file, contents, segments, owner):
    document_id = derived_id(target.id, "document", original.id)
    segment_ids = {derived_id(target.id, "segment", segment.id): segment.id for segment in segments}
    shadow = db.session.get(Document, document_id)
    if shadow:
        if shadow.dataset_id != target.id:
            raise ValueError("Existing shadow document belongs to a different dataset")
        return shadow, segment_ids

    # Use a distinct UploadFile so deleting or editing either dataset cannot change the other's original.
    upload = FileService(db.engine).upload_file(
        filename=original_file.name, content=contents, mimetype=original_file.mime_type,
        user=owner, source="datasets",
    )
    db.session.get(UploadFile, upload.id).used = True
    previous_rule = db.session.get(DatasetProcessRule, original.dataset_process_rule_id)
    rule = DatasetProcessRule(
        dataset_id=target.id, mode=previous_rule.mode, rules=previous_rule.rules, created_by=previous_rule.created_by,
    )
    db.session.add(rule)
    db.session.flush()
    shadow = Document(
        id=document_id, tenant_id=target.tenant_id, dataset_id=target.id, position=original.position,
        data_source_type="upload_file", data_source_info=json.dumps({"upload_file_id": upload.id}),
        dataset_process_rule_id=rule.id, batch=document_id.replace("-", "")[:24],
        name=original.name, created_from=original.created_from, created_by=original.created_by,
        created_at=original.created_at, word_count=original.word_count, doc_type=original.doc_type,
        doc_metadata=deepcopy(original.doc_metadata), doc_form=original.doc_form, doc_language=original.doc_language,
        indexing_status="indexing", enabled=True, archived=False,
    )
    db.session.add(shadow)
    for segment in segments:
        segment_id = derived_id(target.id, "segment", segment.id)
        db.session.add(DocumentSegment(
            id=segment_id, tenant_id=target.tenant_id, dataset_id=target.id, document_id=document_id,
            position=segment.position, content=segment.content, answer=segment.answer,
            word_count=segment.word_count, tokens=segment.tokens, keywords=deepcopy(segment.keywords),
            index_node_id=segment_id, index_node_hash=segment.index_node_hash, created_by=segment.created_by,
            status="indexing", enabled=True,
        ))
    db.session.commit()
    return shadow, segment_ids


def build(source_id, archived_hashes, profile):
    with app.app_context():
        workspace = configured_workspace()
        source, inputs = read_source(workspace, source_id, archived_hashes)
        owner = db.session.get(Account, source.created_by)
        if not owner:
            raise ValueError("Original dataset owner is unavailable")
        owner.set_tenant_id(workspace)
        reranker = profile.get("reranker", RERANKER)
        recall_top_k = profile.get("top_k", RECALL_TOP_K)
        if not isinstance(recall_top_k, int) or not 1 <= recall_top_k <= 50:
            raise ValueError("Candidate recall size must be between 1 and 50")
        target = target_dataset(source, owner, recall_top_k, reranker)
        document_ids, segment_ids = {}, {}
        for original, upload, contents, segments in inputs:
            candidate, mapping = copy_document(target, original, upload, contents, segments, owner)
            document_ids[candidate.id] = original.id
            segment_ids.update(mapping)
            if candidate.indexing_status != "completed":
                IndexingRunner().run_in_indexing_status(candidate)
            db.session.expire_all()
            if candidate.indexing_status != "completed":
                raise RuntimeError(f"Shadow indexing did not complete for dataset {source_id}")
            candidate_segments = db.session.scalars(select(DocumentSegment).where(
                DocumentSegment.document_id == candidate.id,
            ).order_by(DocumentSegment.position)).all()
            if ([(s.position, s.content, s.answer) for s in candidate_segments]
                    != [(s.position, s.content, s.answer) for s in segments]
                    or any(s.status != "completed" for s in candidate_segments)):
                raise RuntimeError("Shadow segments do not exactly match the source")
        old_reranker = (source.retrieval_model or {}).get("reranking_model") or {}
        return source_id, {
            "index_id": target.id,
            "source_name": source.name,
            "documents": document_ids,
            "segments": segment_ids,
            "old_embedding": [source.embedding_model_provider, source.embedding_model],
            "new_embedding": [PROVIDER, EMBEDDING],
            "old_reranker": [old_reranker.get("reranking_provider_name"), old_reranker.get("reranking_model_name")],
            "new_reranker": [PROVIDER, reranker],
            "mixed_reranker": [PROVIDER, RERANKER],
        }


def main():
    archived_hashes = json.loads(base64.b64decode(os.environ["AGENT_TRAINING_ARCHIVED_SHA256"]))
    profile_input = os.getenv("AGENT_TRAINING_SHADOW_PROFILES")
    profiles = json.loads(base64.b64decode(profile_input)) if profile_input else {}
    work = [(source, files, profiles.get(source, {})) for source, files in archived_hashes.items()]
    with ThreadPoolExecutor(max_workers=2) as executor:
        results = dict(executor.map(lambda item: build(*item), work))
    print("KNOWLEDGE_SHADOW_MANIFEST=" + json.dumps({"workspace": configured_workspace(), "aliases": results}))


if __name__ == "__main__":
    main()
