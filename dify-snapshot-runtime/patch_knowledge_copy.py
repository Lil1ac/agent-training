"""Dify 1.11.2 私有副本入口补丁；普通 Console / Service API 调用保持原行为。"""
from pathlib import Path


def replace(path, before, after):
    target = Path('/app/api') / path
    source = target.read_text()
    if source.count(before) != 1:
        raise RuntimeError(f'Knowledge copy patch anchor mismatch: {path}')
    target.write_text(source.replace(before, after))


replace('services/dataset_service.py',
    '        retrieval_model: RetrievalModel | None = None,\n    ):\n        # check if dataset name already exists',
    '        retrieval_model: RetrievalModel | None = None,\n        private_dataset_id: str | None = None,\n    ):\n        # check if dataset name already exists')
replace('services/dataset_service.py',
    '        dataset = Dataset(name=name, indexing_technique=indexing_technique)',
    '        dataset = Dataset(name=name, indexing_technique=indexing_technique)\n        if private_dataset_id:\n            dataset.id = private_dataset_id')
replace('services/dataset_service.py',
    '        created_from: str = "web",\n    ) -> tuple[list[Document], str]:',
    '        created_from: str = "web",\n        private_document_id: str | None = None,\n        private_source_info: dict | None = None,\n        private_defer_indexing: bool = False,\n    ) -> tuple[list[Document], str]:')
replace('services/dataset_service.py',
    '                                    file.name,\n                                    batch,\n                                )\n                                db.session.add(document)',
    '                                    file.name,\n                                    batch,\n                                )\n'
    '                                if private_document_id:\n'
    '                                    document.id = private_document_id\n'
    '                                    document.data_source_info = json.dumps({**data_source_info, **(private_source_info or {})})\n'
    '                                db.session.add(document)')
replace('services/dataset_service.py',
    '                    # trigger async task\n                    if document_ids:',
    '                    # 私有副本由可重投的互斥任务处理，避免 commit / dispatch 窗口丢失任务。\n'
    '                    if private_defer_indexing:\n                        return documents, batch\n'
    '                    # trigger async task\n                    if document_ids:')
replace('services/file_service.py',
    '        source_url: str = "",\n    ) -> UploadFile:',
    '        source_url: str = "",\n        private_file_id: str | None = None,\n    ) -> UploadFile:')
replace('services/file_service.py',
    '        file_uuid = str(uuid.uuid4())\n\n        current_tenant_id = extract_tenant_id(user)',
    '        file_uuid = private_file_id or str(uuid.uuid4())\n\n        current_tenant_id = extract_tenant_id(user)')
# UploadFile 有显式构造器，不接受 id；在生成签名 URL 和独立提交前赋值。
replace('services/file_service.py',
    '        if not upload_file.source_url:',
    '        if private_file_id:\n            upload_file.id = private_file_id\n        if not upload_file.source_url:')
replace('extensions/ext_celery.py', '    imports = [', '    imports = [\n        "knowledge_copy_indexing",')
replace('app.py', '    app.register_blueprint(blueprint)',
    '    from knowledge_content_bridge import export_content\n'
    '    blueprint.add_url_rule("/engine/knowledge-copy/datasets/<uuid:source_id>/documents/<uuid:document_id>/content", view_func=export_content)\n'
    '    from knowledge_copy_bridge import sync_dataset, sync_document, copy_segments\n'
    '    blueprint.add_url_rule("/engine/knowledge-copy/datasets/<uuid:source_id>", view_func=sync_dataset, methods=["PUT"])\n'
    '    blueprint.add_url_rule("/engine/knowledge-copy/datasets/<uuid:source_id>/documents/<uuid:document_id>", view_func=sync_document, methods=["GET", "PUT"])\n'
    '    blueprint.add_url_rule("/engine/knowledge-copy/datasets/<uuid:source_id>/documents/<uuid:document_id>/segments", view_func=copy_segments)\n'
    '    app.register_blueprint(blueprint)')

# 只捕获平台受管文档的解析结果；普通 Dify 文档不受影响。
replace('core/indexing_runner.py', '        # update document status to splitting',
    '        from knowledge_content_bridge import capture_extracted_text\n'
    '        capture_extracted_text(dataset_document, text_docs)\n'
    '        # update document status to splitting')

# 原生父子索引会加载账号；平台副本不能因此丢失正在写入的 ORM 会话。
replace('core/rag/index_processor/processor/parent_child_index_processor.py',
    '                account = AccountService.load_user(document.created_by)',
    '                if document.data_source_info_dict.get("atp_source_id"):\n'
    '                    from knowledge_content_bridge import load_platform_index_account\n'
    '                    account = load_platform_index_account(document)\n'
    '                else:\n'
    '                    account = AccountService.load_user(document.created_by)')

replace('core/indexing_runner.py',
    '    def _load_segments(self, dataset: Dataset, dataset_document: DatasetDocument, documents: list[Document]):\n',
    '    def _load_segments(self, dataset: Dataset, dataset_document: DatasetDocument, documents: list[Document]):\n'
    '        from knowledge_content_bridge import capture_transformed_content, map_parsed_segments\n'
    '        capture_transformed_content(dataset_document, documents)\n')
replace('core/indexing_runner.py',
    '        # update document status to indexing\n        cur_time = naive_utc_now()',
    '        map_parsed_segments(dataset_document)\n'
    '        # update document status to indexing\n        cur_time = naive_utc_now()')
