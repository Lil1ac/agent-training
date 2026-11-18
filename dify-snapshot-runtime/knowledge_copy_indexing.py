"""平台资料副本的可重投索引任务，API 和 worker 必须部署相同扩展镜像。"""
from contextlib import contextmanager

from celery import shared_task
from sqlalchemy import text

from extensions.ext_database import db
from models.dataset import Document


class KnowledgeCopyBusy(Exception):
    pass


@contextmanager
def dataset_lock(workspace, source_id):
    # 独立连接的 session advisory lock 不受 Dify 服务内部 commit 影响；进程退出自动释放。
    with db.engine.connect() as connection:
        key = f"atp-knowledge:{workspace}:{source_id}"
        acquired = connection.scalar(text("SELECT pg_try_advisory_lock(hashtextextended(:key,0))"), {"key": key})
        connection.commit()
        if not acquired:
            raise KnowledgeCopyBusy()
        try:
            yield
        finally:
            connection.execute(text("SELECT pg_advisory_unlock(hashtextextended(:key,0))"), {"key": key})
            connection.commit()


@shared_task(queue="dataset", name="agent_training.index_knowledge_copy")
def index_knowledge_copy(document_id):
    document = db.session.get(Document, document_id)
    if not document:
        return
    source = document.data_source_info_dict or {}
    if not source.get("atp_dataset_id"):
        return
    try:
        with dataset_lock(document.tenant_id, source["atp_dataset_id"]):
            from knowledge_copy_bridge import receipt
            parent = receipt(document.tenant_id, "dataset", source["atp_dataset_id"])
            if not parent or parent["deleted"] or str(parent["runtime_id"]) != document.dataset_id:
                return
            db.session.expire_all()
            document = db.session.get(Document, document_id)
            if not document or document.indexing_status in ("completed", "error"):
                return
            if document.data_source_info_dict.get("atp_platform_content") is not None:
                from knowledge_content_bridge import index_platform_content
                index_platform_content(document)
                return
            parsed = document.data_source_info_dict.get("atp_parsed_content")
            if parsed and parsed.get("stage") == "SEGMENTED":
                # 索引失败后直接复用已回存的解析快照，避免重新解析改变分段编号。
                from knowledge_content_bridge import index_platform_content
                index_platform_content(document, parsed)
                return
            # 原生 retry 会先清理上次残留分段，再执行索引；互斥与 completed 检查防止重复执行。
            from tasks.retry_document_indexing_task import retry_document_indexing_task
            retry_document_indexing_task.run(document.dataset_id, [document.id], document.created_by)
    except KnowledgeCopyBusy:
        # 另一任务正在处理同一库；平台轮询仍会对未完成文档补投。
        return
    finally:
        db.session.remove()
