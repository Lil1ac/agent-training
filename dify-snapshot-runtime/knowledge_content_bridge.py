"""平台正文协议：解析结果导出一次，后续索引只消费平台确认的分段快照。"""
import json
from uuid import UUID
from flask import Response, jsonify
from sqlalchemy import select
from extensions.ext_database import db
from models.dataset import Dataset, DocumentSegment, ChildChunk
from libs.datetime_utils import naive_utc_now


def load_platform_index_account(document):
    """原生 load_user 会关闭全局会话；副本索引使用独立只读会话加载工作区账号。"""
    from sqlalchemy.orm import Session
    from models.account import Account, AccountStatus
    with Session(db.engine, expire_on_commit=False) as session:
        account = session.get(Account, document.created_by)
        if not account or account.status == AccountStatus.BANNED:
            raise ValueError("Invalid index account")
        account.set_tenant_id(document.tenant_id)
        if account.current_tenant_id != document.tenant_id:
            raise ValueError("Invalid index workspace")
        return account


def capture_extracted_text(document, text_docs):
    info = document.data_source_info_dict
    if info.get("atp_source_id"):
        original = info.get("atp_original_text", "\n\n".join(d.page_content for d in text_docs))
        snapshot = info.get("atp_parsed_content") or {
            "stage": "EXTRACTED", "originalText": original, "docForm": document.doc_form, "segments": []}
        document.data_source_info = json.dumps({**info, "atp_original_text": original, "atp_parsed_content": snapshot})
        db.session.commit()


def capture_transformed_content(document, documents):
    """在 token 计数、分段落库和向量写入之前持久化 Dify 已生成的完整分段。"""
    info = document.data_source_info_dict
    if not info.get("atp_source_id"):
        return
    snapshot = {"stage": "SEGMENTED", "originalText": info.get("atp_original_text", ""),
                "docForm": document.doc_form, "segments": [
                    {"id": d.metadata["doc_id"], "position": position, "content": d.page_content,
                     "answer": d.metadata.get("answer"), "enabled": True,
                     "children": [{"id": child.metadata["doc_id"], "content": child.page_content}
                                  for child in (d.children or [])]}
                    for position, d in enumerate(documents, start=1)]}
    validate_content(snapshot, document.doc_form)
    document.data_source_info = json.dumps({**info, "atp_parsed_content": snapshot})
    db.session.commit()


def map_parsed_segments(document):
    info = document.data_source_info_dict
    snapshot = info.get("atp_parsed_content")
    if not snapshot or snapshot.get("stage") != "SEGMENTED":
        return
    # 初次解析使用 Dify 生成的 index_node_id 作为稳定的内容编号。
    ids = {s["id"] for s in snapshot["segments"]}
    rows = db.session.scalars(select(DocumentSegment).where(DocumentSegment.document_id == document.id)).all()
    document.data_source_info = json.dumps({**info, "atp_segment_ids": {r.id: r.index_node_id for r in rows if r.index_node_id in ids}})
    db.session.commit()


def export_content(source_id, document_id):
    from knowledge_copy_bridge import context, receipt_table, current_document
    workspace, _ = context()
    receipt_table()
    document = current_document(workspace, source_id, document_id)
    if not document:
        return Response(status=404)
    info = document.data_source_info_dict
    if info.get("atp_platform_content") is not None:
        return jsonify(info["atp_platform_content"])
    if info.get("atp_parsed_content") is not None:
        return jsonify(info["atp_parsed_content"])
    if document.indexing_status != "completed":
        # 尚未产生解析结果是正常阶段，不与并发冲突或解析失败混淆。
        return Response(status=204)
    segments = db.session.scalars(select(DocumentSegment).where(DocumentSegment.document_id == document.id)
                                 .order_by(DocumentSegment.position)).all()
    children = db.session.scalars(select(ChildChunk).where(ChildChunk.document_id == document.id)
                                 .order_by(ChildChunk.position)).all()
    value = {"originalText": info.get("atp_original_text", "\n\n".join(s.content for s in segments)),
             "docForm": document.doc_form, "segments": [
                 {"id": s.id, "position": s.position, "content": s.content, "answer": s.answer,
                  "enabled": s.enabled, "children": [{"id": c.id, "content": c.content} for c in children if c.segment_id == s.id]}
                 for s in segments]}
    return jsonify(value)


def validate_content(value, doc_form):
    if not isinstance(value, dict) or value.get("stage", "SEGMENTED") != "SEGMENTED" or value.get("docForm") != doc_form or not isinstance(value.get("originalText"), str):
        raise ValueError("Invalid platform content")
    segments = value.get("segments")
    if not isinstance(segments, list) or len(segments) > 20000:
        raise ValueError("Invalid platform segments")
    seen = set()
    for segment in segments:
        if not isinstance(segment, dict) or not isinstance(segment.get("id"), str):
            raise ValueError("Invalid platform segment")
        identity = str(UUID(segment["id"]))
        if identity in seen or type(segment.get("enabled")) is not bool or not isinstance(segment.get("content"), str) or not segment["content"].strip():
            raise ValueError("Invalid platform segment")
        seen.add(identity)
        if doc_form == "qa_model" and (not isinstance(segment.get("answer"), str) or not segment["answer"].strip()):
            raise ValueError("QA answer required")
        if not isinstance(segment.get("children", []), list):
            raise ValueError("Invalid child chunks")
        if doc_form == "hierarchical_model" and not segment.get("children"):
            raise ValueError("Child chunks required")
        for child in segment.get("children", []):
            if not isinstance(child, dict) or not isinstance(child.get("id"), str):
                raise ValueError("Invalid child chunk")
            UUID(child["id"])
            if not isinstance(child.get("content"), str) or not child["content"].strip():
                raise ValueError("Invalid child content")


def index_platform_content(document, value=None):
    """在既有数据集互斥锁内执行；失败重试先清理本文件的残留索引。"""
    from core.rag.index_processor.index_processor_factory import IndexProcessorFactory
    info = document.data_source_info_dict
    value = value if value is not None else info["atp_platform_content"]
    validate_content(value, document.doc_form)
    dataset = db.session.get(Dataset, document.dataset_id)
    processor = IndexProcessorFactory(document.doc_form).init_index_processor()
    try:
        old = db.session.scalars(select(DocumentSegment).where(DocumentSegment.document_id == document.id)).all()
        if old:
            processor.clean(dataset, [s.index_node_id for s in old], with_keywords=True, delete_child_chunks=True)
        db.session.query(ChildChunk).filter(ChildChunk.document_id == document.id).delete()
        db.session.query(DocumentSegment).filter(DocumentSegment.document_id == document.id).delete()
        document.indexing_status = "indexing"
        db.session.commit()
        enabled = [s for s in value["segments"] if s["enabled"]]
        if document.doc_form == "hierarchical_model":
            chunks = {"parent_mode": "paragraph", "parent_child_chunks": [
                {"parent_content": s["content"], "child_contents": [c["content"] for c in s["children"]]} for s in enabled]}
        elif document.doc_form == "qa_model":
            chunks = {"qa_chunks": [{"question": s["content"], "answer": s["answer"]} for s in enabled]}
        else:
            chunks = [s["content"] for s in enabled]
        if enabled:
            processor.index(dataset, document, chunks)
        rows = db.session.scalars(select(DocumentSegment).where(DocumentSegment.document_id == document.id)
                                  .order_by(DocumentSegment.position)).all()
        if len(rows) != len(enabled):
            raise ValueError("Unexpected indexed segment count")
        mapping = {}
        for row, source in zip(rows, enabled):
            row.enabled = True
            row.status = "completed"
            row.completed_at = naive_utc_now()
            mapping[row.id] = source["id"]
        document.data_source_info = json.dumps({**info, "atp_segment_ids": mapping})
        document.indexing_status = "completed"
        document.completed_at = naive_utc_now()
        document.error = None
        document.word_count = sum(len(s["content"]) for s in enabled)
        db.session.commit()
    except Exception:
        db.session.rollback()
        document.indexing_status = "error"
        document.error = "Platform content indexing failed"
        db.session.commit()
        raise
