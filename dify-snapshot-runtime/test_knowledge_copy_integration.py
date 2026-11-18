"""隔离 Dify 数据库内验证原生创建、索引、响应丢失和删除；不调用付费模型。"""
import base64
import hashlib
import json
import os
import unittest
from concurrent.futures import ThreadPoolExecutor
from threading import Event
from unittest.mock import patch
from uuid import uuid4, UUID
from app_factory import create_app
from extensions.ext_database import db
from models.dataset import Dataset, Document, DocumentSegment
from models.model import UploadFile
from sqlalchemy import select, func
import knowledge_copy_bridge as bridge
from knowledge_copy_indexing import index_knowledge_copy
from knowledge_index_aliases import aliases_for_graph


class KnowledgeCopyIntegrationTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        assert os.environ.get("DB_DATABASE", "").startswith("knowledge_it_"), "Only use an isolated test database"
        cls.app = create_app()
        from graph_engine_bridge import run_graph
        cls.app.add_url_rule('/run', endpoint='agent_training_snapshots.run_graph', view_func=run_graph, methods=['POST'])
        cls.app.add_url_rule('/copy/<uuid:source_id>', view_func=bridge.sync_dataset, methods=['PUT'])
        cls.app.add_url_rule('/copy/<uuid:source_id>/docs/<uuid:document_id>', view_func=bridge.sync_document, methods=['PUT', 'GET'])
        cls.app.add_url_rule('/copy/<uuid:source_id>/docs/<uuid:document_id>/segments', view_func=bridge.copy_segments)
        from knowledge_content_bridge import export_content
        cls.app.add_url_rule('/copy/<uuid:source_id>/docs/<uuid:document_id>/content', view_func=export_content)

    def setUp(self):
        self.source, self.document = uuid4(), uuid4()
        self.client = self.app.test_client()
        # 验证真实 worker 函数，但不把测试消息发送给任何现有 worker。
        self.dispatch = patch.object(bridge.index_knowledge_copy, 'delay').start()
        self.workspace = os.environ['AGENT_TRAINING_ENGINE_WORKSPACE_ID']
        self.root = f'/copy/{self.source}'
        self.path = f'{self.root}/docs/{self.document}'
        self.dataset_payload = dict(revision=1, configuration=dict(name='知识副本测试', indexing_technique='economy', retrieval_model={
            'search_method':'keyword_search', 'reranking_enable':False, 'top_k':3, 'score_threshold_enabled':False}))
        content = b'The training knowledge marker is orange-planet. Repeatable local knowledge indexing.'
        self.payload = dict(revision=1, filename='same-name.txt', mime_type='text/plain',
            sha256=hashlib.sha256(content).hexdigest(), content=base64.b64encode(content).decode(),
            configuration={'indexing_technique':'economy', 'doc_form':'text_model', 'doc_language':'English',
                           'process_rule':{'mode':'automatic'}})

    def tearDown(self):
        patch.stopall()

    def send(self, path, payload, expected=200):
        response = self.client.put(path, json=payload)
        self.assertEqual(response.status_code, expected, f'{path}: status {response.status_code}')
        return response.get_json()

    def retrieve(self):
        graph = {'nodes':[
            {'id':'start','data':{'type':'start','title':'Start','variables':[{'variable':'text','label':'Text','type':'text-input','required':True,'max_length':200}]}},
            {'id':'knowledge','data':{'type':'knowledge-retrieval','title':'Knowledge','query_variable_selector':['start','text'],
                'dataset_ids':[str(self.source)],'retrieval_mode':'multiple','multiple_retrieval_config':{'top_k':3,'reranking_enable':False}}},
            {'id':'end','data':{'type':'end','title':'End','outputs':[{'variable':'result','value_selector':['knowledge','result'],'value_type':'array[object]'}]}}
        ],'edges':[
            {'id':'a','source':'start','sourceHandle':'source','target':'knowledge','targetHandle':'target','data':{'sourceType':'start','targetType':'knowledge-retrieval'}},
            {'id':'b','source':'knowledge','sourceHandle':'source','target':'end','targetHandle':'target','data':{'sourceType':'knowledge-retrieval','targetType':'end'}}
        ]}
        with self.client.post('/run', json=dict(mode='workflow', run_id=str(uuid4()), task_id=str(uuid4()), user=str(uuid4()),
                                                graph=graph, inputs={'text':'orange'})) as response:
            events = [json.loads(line[5:]) for line in response.data.decode().splitlines() if line.startswith('data:')]
            final = next((event['data'] for event in events if event.get('event') == 'workflow_finished'), None)
            self.assertIsNotNone(final, 'Workflow should produce a terminal result')
            self.assertEqual(final['status'], 'succeeded')
            hits = final['outputs']['result']
            self.assertTrue(hits, 'Knowledge node should retrieve an indexed segment')
            self.assertEqual(hits[0]['metadata']['dataset_id'], str(self.source))
            self.assertEqual(hits[0]['metadata']['document_id'], str(self.document))
            return hits

    def test_extracted_body_is_available_while_splitting_and_after_failure(self):
        from core.indexing_runner import IndexingRunner
        self.send(self.root, self.dataset_payload)
        copied = self.send(self.path, self.payload)
        self.assertEqual(self.client.get(self.path + '/content').status_code, 204)
        splitting, release = Event(), Event()
        def fail_splitting(*args, **kwargs):
            splitting.set()
            if not release.wait(20): raise RuntimeError('Test release timeout')
            raise ValueError('synthetic splitting failure')
        def work():
            with self.app.app_context(): index_knowledge_copy.run(copied['runtime_id'])
        with patch.object(IndexingRunner, '_transform', side_effect=fail_splitting), ThreadPoolExecutor(max_workers=1) as pool:
            task = pool.submit(work)
            try:
                self.assertTrue(splitting.wait(15))
                response = self.client.get(self.path + '/content')
                self.assertEqual(response.status_code, 200)
                snapshot = response.get_json()
                self.assertEqual(snapshot['stage'], 'EXTRACTED')
                self.assertEqual(snapshot['originalText'], base64.b64decode(self.payload['content']).decode())
                self.assertEqual(snapshot['segments'], [])
                self.assertEqual(self.client.get(self.path).get_json()['status'], 'INDEXING')
            finally: release.set()
            task.result(timeout=15)
        self.assertEqual(self.client.get(self.path).get_json()['status'], 'FAILED')
        self.assertEqual(self.client.get(self.path + '/content').get_json(), snapshot)
        self.send(self.path, {**self.payload, 'platform_content':snapshot}, 400)
        self.send(self.path, {**self.payload, 'revision':2})
        with self.app.app_context(): index_knowledge_copy.run(copied['runtime_id'])
        complete = self.client.get(self.path + '/content').get_json()
        self.assertEqual(complete['stage'], 'SEGMENTED')
        self.assertEqual(complete['originalText'], snapshot['originalText'])
        self.assertEqual(self.retrieve()[0]['metadata']['segment_id'], complete['segments'][0]['id'])

    def test_segments_survive_storage_failure_and_retry_without_reparsing(self):
        from core.indexing_runner import IndexingRunner
        self.send(self.root, self.dataset_payload)
        copied = self.send(self.path, self.payload)
        # 即使原生分段写入/token 计数失败，切分结果也已持久化，可回存平台。
        with self.app.app_context(), patch('core.indexing_runner.DatasetDocumentStore.add_documents', side_effect=ValueError('synthetic segment storage failure')):
            index_knowledge_copy.run(copied['runtime_id'])
        self.assertEqual(self.client.get(self.path).get_json()['status'], 'FAILED')
        snapshot = self.client.get(self.path + '/content').get_json()
        self.assertEqual(snapshot['stage'], 'SEGMENTED')
        self.assertTrue(snapshot['segments'])
        altered = json.loads(json.dumps(snapshot)); altered['segments'][0]['content'] = 'forbidden same-generation edit'
        self.send(self.path, {**self.payload, 'revision':2, 'platform_content':altered}, 400)
        self.send(self.path, {**self.payload, 'revision':2, 'platform_content':snapshot})
        with self.app.app_context(), patch.object(IndexingRunner, '_extract', side_effect=AssertionError('Must not reparse completed snapshot')):
            index_knowledge_copy.run(copied['runtime_id'])
        self.assertEqual(self.client.get(self.path + '/content').get_json(), snapshot)
        self.assertEqual(self.retrieve()[0]['metadata']['segment_id'], snapshot['segments'][0]['id'])

    def test_segments_are_exported_before_slow_index_finishes(self):
        from core.indexing_runner import IndexingRunner
        self.send(self.root, self.dataset_payload); copied = self.send(self.path, self.payload)
        entered, release = Event(), Event(); original_load = IndexingRunner._load
        def slow_load(runner, *args, **kwargs):
            entered.set()
            if not release.wait(20): raise RuntimeError('Test release timeout')
            return original_load(runner, *args, **kwargs)
        def work():
            with self.app.app_context(): index_knowledge_copy.run(copied['runtime_id'])
        with patch.object(IndexingRunner, '_load', slow_load), ThreadPoolExecutor(max_workers=1) as pool:
            task = pool.submit(work)
            try:
                self.assertTrue(entered.wait(15))
                snapshot = self.client.get(self.path + '/content').get_json()
                self.assertEqual(snapshot['stage'], 'SEGMENTED'); self.assertTrue(snapshot['segments'])
                self.assertEqual(self.client.get(self.path).get_json()['status'], 'INDEXING')
            finally: release.set()
            task.result(timeout=15)
        self.assertEqual(self.client.get(self.path + '/content').get_json(), snapshot)
        self.retrieve()

    def test_platform_content_survives_edit_rebuild_and_disable(self):
        self.send(self.root, self.dataset_payload)
        copied = self.send(self.path, self.payload)
        with self.app.app_context():
            index_knowledge_copy.run(copied['runtime_id'])
        response = self.client.get(self.path + '/content')
        self.assertEqual(response.status_code, 200)
        canonical = response.get_json()
        self.assertEqual(canonical['originalText'], base64.b64decode(self.payload['content']).decode())
        self.assertTrue(canonical['segments'])
        segment = canonical['segments'][0]
        segment['content'] = 'orange platform edited marker preserved across rebuilds'
        canonical['segments'] = [segment, dict(id=str(uuid4()), position=2, content='orange disabled secret marker', enabled=False, children=[])]
        for generation in (2, 3):
            self.send(self.root, {**self.dataset_payload, 'generation':generation, 'revision':generation})
            payload = {**self.payload, 'generation':generation, 'revision':generation, 'platform_content':canonical}
            copied = self.send(self.path, payload)
            with self.app.app_context():
                index_knowledge_copy.run(copied['runtime_id'])
                rows = db.session.scalars(select(DocumentSegment).where(DocumentSegment.document_id == copied['runtime_id'])).all()
                self.assertEqual([r.content for r in rows], [segment['content']])
            self.assertEqual(self.client.get(self.path + '/content').get_json(), canonical)
            hits = self.retrieve()
            self.assertEqual(hits[0]['metadata']['segment_id'], segment['id'])
            self.assertIn('platform edited marker', hits[0]['content'])
            altered = json.loads(json.dumps(canonical))
            altered['segments'][0]['content'] = 'same generation mutation'
            self.send(self.path, {**payload, 'platform_content':altered}, 400)
        canonical['segments'][0]['enabled'] = False
        self.send(self.root, {**self.dataset_payload, 'generation':4, 'revision':4})
        copied = self.send(self.path, {**self.payload, 'generation':4, 'revision':4, 'platform_content':canonical})
        with self.app.app_context():
            index_knowledge_copy.run(copied['runtime_id'])
            self.assertEqual(db.session.scalar(select(func.count()).select_from(DocumentSegment).where(DocumentSegment.document_id == copied['runtime_id'])), 0)
        self.assertEqual(self.client.get(self.path).get_json()['status'], 'READY')
        self.send(self.root, {'generation':4, 'revision':5, 'deleted':True})

    def test_platform_index_failure_retries_same_snapshot(self):
        self.send(self.root, self.dataset_payload)
        canonical = dict(originalText='original source', docForm='text_model', segments=[
            dict(id=str(uuid4()), position=1, content='orange recovered platform segment', enabled=True, children=[])])
        payload = {**self.payload, 'platform_content':canonical}
        copied = self.send(self.path, payload)
        with self.app.app_context():
            from core.rag.index_processor.index_processor_factory import IndexProcessorFactory
            real = IndexProcessorFactory('text_model').init_index_processor()
            original = real.index
            # 索引已写入后故障，重试必须清掉残留，而不是重复追加。
            def fail_after_write(*args, **kwargs):
                original(*args, **kwargs)
                raise RuntimeError('synthetic index failure')
            with patch.object(IndexProcessorFactory, 'init_index_processor', return_value=real), patch.object(real, 'index', side_effect=fail_after_write):
                with self.assertRaises(RuntimeError):
                    index_knowledge_copy.run(copied['runtime_id'])
        self.assertEqual(self.client.get(self.path).get_json()['status'], 'FAILED')
        self.send(self.path, {**payload, 'revision':2})
        with self.app.app_context():
            index_knowledge_copy.run(copied['runtime_id'])
            self.assertEqual(db.session.scalar(select(func.count()).select_from(DocumentSegment).where(DocumentSegment.document_id == copied['runtime_id'])), 1)
        self.assertEqual(self.retrieve()[0]['metadata']['segment_id'], canonical['segments'][0]['id'])
        self.send(self.root, {'revision':3, 'deleted':True})

    def test_qa_and_hierarchical_snapshots_use_native_storage(self):
        from models.dataset import ChildChunk
        from knowledge_content_bridge import index_platform_content
        self.send(self.root, self.dataset_payload)
        copied = self.send(self.path, self.payload)
        # 原生分段存储实际执行；只替换付费向量调用，不调用自动问答生成模型。
        for form, processor in [('qa_model', 'qa_index_processor'), ('hierarchical_model', 'parent_child_index_processor')]:
            with self.subTest(form=form), self.app.app_context():
                document = db.session.get(Document, copied['runtime_id'])
                dataset = db.session.get(Dataset, document.dataset_id)
                dataset.indexing_technique = 'high_quality'; document.doc_form = form
                segment = dict(id=str(uuid4()), position=1, content='orange question or parent', answer='platform answer', enabled=True,
                               children=[dict(id=str(uuid4()), content='orange child one'), dict(id=str(uuid4()), content='orange child two')] if form == 'hierarchical_model' else [])
                snapshot = dict(originalText='unchanged original', docForm=form, segments=[segment])
                document.data_source_info = json.dumps({**document.data_source_info_dict, 'atp_platform_content':snapshot})
                db.session.commit()
                # 清理上一个格式的测试行，两个格式各验证独立首次建索引。
                db.session.query(DocumentSegment).filter(DocumentSegment.document_id == document.id).delete(); db.session.commit()
                with patch('core.rag.index_processor.processor.' + processor + '.Vector'), patch('core.rag.docstore.dataset_docstore.ModelManager') as manager:
                    manager.return_value.get_model_instance.return_value.get_text_embedding_num_tokens.side_effect = lambda texts: [len(t) for t in texts]
                    index_platform_content(document)
                rows = db.session.scalars(select(DocumentSegment).where(DocumentSegment.document_id == document.id)).all()
                self.assertEqual(len(rows), 1)
                if form == 'qa_model': self.assertEqual(rows[0].answer, 'platform answer')
                else:
                    children = db.session.scalars(select(ChildChunk).where(ChildChunk.document_id == document.id).order_by(ChildChunk.position)).all()
                    self.assertEqual([c.content for c in children], ['orange child one', 'orange child two'])
                self.assertEqual(document.data_source_info_dict['atp_segment_ids'][rows[0].id], segment['id'])

    def test_native_copy_index_retry_and_delete(self):
        first = self.send(self.root, self.dataset_payload)
        self.assertEqual(first, self.send(self.root, self.dataset_payload))
        copied = self.send(self.path, self.payload)
        self.assertEqual(copied, self.send(self.path, self.payload))
        self.assertEqual(copied['status'], 'INDEXING')
        self.assertNotEqual(copied['runtime_id'], str(self.document))
        with self.app.app_context():
            index_knowledge_copy.run(copied['runtime_id'])
        status = self.client.get(self.path).get_json()
        self.assertEqual(status['status'], 'READY')
        self.retrieve()
        with self.app.app_context():
            count = db.session.scalar(select(func.count()).select_from(DocumentSegment).where(DocumentSegment.document_id == copied['runtime_id']))
            self.assertGreater(count, 0)
            index_knowledge_copy.run(copied['runtime_id'])
            self.assertEqual(db.session.scalar(select(func.count()).select_from(DocumentSegment).where(DocumentSegment.document_id == copied['runtime_id'])), count)
            aliases = aliases_for_graph(self.workspace, {'nodes':[{'data':{'type':'knowledge-retrieval','dataset_ids':[str(self.source)]}}]})
            self.assertEqual(aliases[str(self.source)].documents[copied['runtime_id']], str(self.document))
        preview = self.client.get(self.path+'/segments')
        self.assertEqual(preview.status_code, 200)
        self.assertGreater(preview.get_json()['total'], 0)
        self.send(self.path, {**self.payload, 'sha256':'bad'}, 400)
        # 同名文件是两个独立资料，不覆盖第一个原件和索引。
        second = self.send(self.root+'/docs/'+str(uuid4()), self.payload)
        self.assertNotEqual(second['runtime_id'], copied['runtime_id'])
        self.send(self.path, {'revision':2, 'deleted':True})
        self.send(self.path, self.payload, 409)
        self.send(self.path, {'revision':2, 'deleted':True})
        self.send(self.root, {'revision':2, 'deleted':True})
        self.send(self.root, self.dataset_payload, 409)

    def test_rebuild_rotates_copies_and_preserves_workflow_references(self):
        initial_dataset = self.send(self.root, self.dataset_payload)
        initial_document = self.send(self.path, self.payload)
        with self.app.app_context():
            index_knowledge_copy.run(initial_document['runtime_id'])
        self.retrieve()
        # 只删除运行端副本，随后完全使用上传载荷重新生成；公开编号不变。
        self.send(self.root, {'revision':2, 'deleted':True})
        generation2 = self.send(self.root, {**self.dataset_payload, 'generation':2, 'revision':3})
        document2 = self.send(self.path, {**self.payload, 'generation':2, 'revision':3,
            'configuration':{**self.payload['configuration'], 'process_rule':{'mode':'custom','rules':{
                'pre_processing_rules':[{'id':'remove_extra_spaces','enabled':True}],
                'segmentation':{'separator':'. ', 'max_tokens':80,'chunk_overlap':5}}}}})
        self.assertNotEqual(generation2['runtime_id'], initial_dataset['runtime_id'])
        self.assertNotEqual(document2['runtime_id'], initial_document['runtime_id'])
        # 迟到的旧代写入、删除与 worker 消息均不能覆盖新代。
        self.send(self.root, self.dataset_payload, 409)
        self.send(self.path, self.payload, 409)
        self.send(self.path, {'generation':1, 'revision':99, 'deleted':True}, 409)
        with self.app.app_context():
            index_knowledge_copy.run(initial_document['runtime_id'])
            index_knowledge_copy.run(document2['runtime_id'])
            self.assertIsNone(db.session.get(UploadFile, bridge.copy_id(self.workspace, 'file', self.document)))
        self.assertEqual(self.client.get(self.path).get_json()['status'], 'READY')
        self.assertEqual(self.client.get(self.path+'/segments').status_code, 200)
        self.retrieve()
        # 更晚的同代重复请求仍是幂等的；无需再次创建文件和文档。
        self.send(self.root, {**self.dataset_payload, 'generation':2, 'revision':3})
        self.send(self.root, {'generation':2, 'revision':4, 'deleted':True})
        self.send(self.path, {'generation':2, 'revision':4, 'deleted':True})

    def test_high_quality_requires_explicit_embedding_instead_of_dify_default(self):
        self.send(self.root, {**self.dataset_payload, 'configuration':{
            **self.dataset_payload['configuration'], 'indexing_technique':'high_quality'}}, 400)

    def test_dispatch_failure_recovers_without_creating_another_document(self):
        self.send(self.root, self.dataset_payload)
        self.dispatch.side_effect = RuntimeError('synthetic broker outage')
        self.send(self.path, self.payload, 502)
        runtime_id = bridge.copy_id(self.workspace, 'document', self.document)
        with self.app.app_context():
            self.assertIsNotNone(db.session.get(Document, runtime_id))
        self.dispatch.side_effect = None
        recovered = self.send(self.path, self.payload)
        self.assertEqual(recovered['runtime_id'], runtime_id)
        with self.app.app_context():
            self.assertEqual(db.session.scalar(select(func.count()).select_from(Document).where(Document.id == runtime_id)), 1)
            index_knowledge_copy.run(runtime_id)
        self.assertEqual(self.client.get(self.path).get_json()['status'], 'READY')
        self.send(self.root, {'revision':2, 'deleted':True})

    def test_delete_cleans_file_even_when_document_creation_failed(self):
        self.send(self.root, self.dataset_payload)
        invalid = {**self.payload, 'configuration':{'indexing_technique':'invalid'}}
        self.send(self.path, invalid, 400)
        file_id = bridge.copy_id(self.workspace, 'file', self.document)
        with self.app.app_context():
            self.assertIsNotNone(db.session.get(UploadFile, file_id))
        self.send(self.root, {'revision':2, 'deleted':True})
        self.send(self.path, {'revision':2, 'deleted':True})
        with self.app.app_context():
            self.assertIsNone(db.session.get(UploadFile, file_id))

    def test_error_retry_survives_receipt_before_document_reset(self):
        self.send(self.root, self.dataset_payload)
        copied = self.send(self.path, self.payload)
        with self.app.app_context():
            document = db.session.get(Document, copied['runtime_id'])
            document.indexing_status = 'error'
            document.error = 'synthetic failure'
            db.session.commit()
            # 模拟回执已写入 v2，重置文档状态之前进程退出。
            bridge.fence(self.workspace, 'document', self.document, 2, False, copied['runtime_id'])
        retry = self.send(self.path, {**self.payload, 'revision':2})
        self.assertEqual(retry['status'], 'INDEXING')
        with self.app.app_context():
            index_knowledge_copy.run(copied['runtime_id'])
        self.assertEqual(self.client.get(self.path).get_json()['status'], 'READY')
        self.send(self.root, {'revision':3, 'deleted':True})


if __name__ == '__main__':
    unittest.main()
