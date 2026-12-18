"""真实网关、原生工作流与 PostgreSQL 联调。数据仅写入本次隔离环境。"""
from __future__ import annotations

import json
import os
import re
import secrets
import subprocess
import time
from copy import deepcopy
from datetime import datetime, timedelta, timezone
from pathlib import Path
from uuid import uuid4

import httpx

from verify_run_chain import service_url, user_headers, verification_db

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / os.environ.get('AGENT_VERIFICATION_CACHE', '.cache/access-verification')


def branch_graph():
    # 两条出口都有效。交换去向后，同一输入的输出值应跟随保存后的连线变化。
    return {'flowVersion': 'training.flow/1', 'nodes': [
        {'id': 'start', 'position': {'x': 50, 'y': 200},
         'data': {'type': 'start', 'title': '开始', 'variables': [
             {'variable': 'text', 'label': 'Text', 'type': 'text-input', 'required': True, 'max_length': 200}]}},
        {'id': 'choice', 'position': {'x': 350, 'y': 200},
         'data': {'type': 'if-else', 'title': '选择分支', 'cases': [
             {'case_id': 'match', 'logical_operator': 'and', 'conditions': [
                 {'variable_selector': ['start', 'text'], 'comparison_operator': 'is', 'value': 'edge-proof'}]}]}},
        *[{'id': name, 'position': {'x': 650, 'y': y},
           'data': {'type': 'template-transform', 'title': name, 'template': name, 'variables': []}}
          for name, y in [('before', 70), ('after', 370)]],
        {'id': 'merge', 'data': {'type': 'variable-aggregator', 'output_type': 'string',
                                  'variables': [['before', 'output'], ['after', 'output']]}},
        {'id': 'end', 'data': {'type': 'end', 'outputs': [
            {'variable': 'result', 'value_selector': ['merge', 'output']}]}}],
        'edges': [{'id': 'start-choice', 'source': 'start', 'target': 'choice'},
                  {'id': 'match', 'source': 'choice', 'target': 'before', 'port': 'match'},
                  {'id': 'other', 'source': 'choice', 'target': 'after', 'port': 'false'},
                  {'id': 'before-merge', 'source': 'before', 'target': 'merge'},
                  {'id': 'after-merge', 'source': 'after', 'target': 'merge'},
                  {'id': 'end', 'source': 'merge', 'target': 'end'}]}


class AccessVerification:
    def __init__(self):
        self.database = verification_db()
        self.http = httpx.Client(timeout=40, trust_env=False)
        self.report = {'started_at': time.strftime('%Y-%m-%dT%H:%M:%S%z'), 'checks': []}
        self.fixture = {'datasets': [], 'task_ids': []}

    def sql(self, statement):
        result = subprocess.run(['docker', 'exec', '-i', self.database, 'psql', '-U', 'postgres',
                                 '-d', 'verification', '-At', '-v', 'ON_ERROR_STOP=1'],
                                input=statement, text=True, encoding='utf-8', capture_output=True)
        if result.returncode:
            raise RuntimeError('Verification SQL failed: ' + result.stderr)
        return result.stdout.strip()

    def rows(self, query):
        return json.loads(self.sql(f"SELECT coalesce(json_agg(t),'[]'::json) FROM ({query}) t"))

    def call(self, method, path, *, user=None, role='student', status=200, service="gateway", headers=None, **kwargs):
        auth = user_headers(user, role) if user else {}
        auth.update(headers or {})
        response = self.http.request(method, service_url(service) + path, headers=auth, **kwargs)
        assert response.status_code == status, (path, response.status_code, response.text[:1000])
        if status != 200:
            return response
        body = response.json()
        assert body.get('code') == 200, (path, body)
        return body.get('data')

    def check(self, name, **details):
        self.report['checks'].append({'name': name, **details})
        self.save()
        print(name, json.dumps(details, ensure_ascii=True), flush=True)

    def save(self):
        CACHE.mkdir(parents=True, exist_ok=True)
        (CACHE / 'access-results.json').write_text(json.dumps(self.report, indent=2, ensure_ascii=False), encoding='utf-8')
        (CACHE / 'fixtures.json').write_text(json.dumps(self.fixture, indent=2, ensure_ascii=False), encoding='utf-8')

    def accounts(self):
        for name in ['alice', 'bob', 'teacher']:
            username = 'verify-' + name + '-' + uuid4().hex[:8]
            data = self.call('POST', '/agent/api/users/register', json={
                'username': username, 'password': secrets.token_urlsafe(24), 'role': 'admin',
                'id': str(uuid4()), 'externalId': 'injected-external-id'})
            assert data['role'] == 'student' and not data.get('externalId'), data
            self.fixture[name] = data['id']
        self.sql(f"UPDATE users SET role='teacher' WHERE id='{self.fixture['teacher']}'")
        alice, bob, teacher = (self.fixture[n] for n in ['alice', 'bob', 'teacher'])
        self.call('PATCH', f'/agent/api/users/{bob}', user=alice, status=403, json={'role': 'admin'})
        self.call('PATCH', f'/agent/api/users/{bob}', user=teacher, role='teacher', status=403, json={'role': 'admin'})
        assert self.sql(f"SELECT role FROM users WHERE id='{bob}'") == 'student'
        self.call('GET', '/api/task/list', service="task", status=401,
                  headers={'X-User-Id': alice, 'X-User-Role': 'admin'})
        self.call('GET', '/api/task/list', service="task", user=alice, status=403,
                  headers={'X-User-Id': bob})
        self.call('GET', '/agent/api/execution-trace/teacher/overview', status=401,
                  headers=user_headers(alice, token_type='refresh'))
        self.call('GET', '/internal/tasks/summaries', service="task", user=teacher, role='teacher', status=401)
        self.call('POST', '/internal/executions/save-trace', service="execution", status=401,
                  headers={'X-Inner-Action': 'true'}, json={})
        self.check('identity_and_roles', registered_students=3, role_injection_rejected=True,
                   forged_headers_rejected=True, refresh_and_internal_entry_rejected=True)

    def create_task(self, name, published=False):
        task = self.call('POST', '/agent/api/task/manage/from-graph', user=self.fixture['teacher'], role='teacher',
                         json={'name': name, 'mode': 'workflow', 'graph': branch_graph()})
        self.fixture['task_ids'].append(task['id'])
        if published:
            self.call('POST', f"/agent/api/task/manage/{task['id']}/publish", user=self.fixture['teacher'], role='teacher')
        self.save()
        return task['id']

    def tasks_and_workflows(self):
        alice, bob = self.fixture['alice'], self.fixture['bob']
        task = self.create_task('权限与连线验证')
        self.fixture['task'] = task
        self.call('GET', '/agent/api/task/' + task, user=alice, status=403)
        self.call('POST', '/agent/api/task/manage/from-graph', user=alice, status=403,
                  json={'name': 'forbidden', 'mode': 'workflow', 'graph': branch_graph()})
        self.call('POST', f'/agent/api/task/manage/{task}/publish', user=self.fixture['teacher'], role='teacher')
        workflow = self.call('POST', '/agent/api/lab/experiment/workflow', user=alice,
                             json={'userId': alice, 'taskId': task, 'graphData': branch_graph()})
        self.fixture['workflow'] = workflow['id']
        self.call('POST', '/agent/api/lab/experiment/workflow', user=bob, status=403,
                  json={'userId': alice, 'taskId': task, 'graphData': {'nodes': [], 'edges': []}})
        self.call('POST', '/agent/api/lab/experiment/reset', user=bob, status=403,
                  params={'userId': alice, 'taskId': task})
        self.call('GET', '/agent/api/lab/experiment/workflow/by-id/' + workflow['id'], user=bob, status=403)
        self.call('DELETE', '/agent/api/lab/experiment/workflow/' + workflow['id'], user=bob, status=403)
        self.call('GET', '/agent/api/lab/experiment/workflow/by-id/' + workflow['id'], user=self.fixture['teacher'], role='teacher')
        items = self.call('GET', '/agent/api/lab/experiment/list', user=bob)
        assert not items, items
        self.check('task_and_workflow_ownership', unpublished_task_hidden=True, unauthorized_mutations_rejected=True,
                   owner_workflow_preserved=True, teacher_review_allowed=True)

    def run(self, *, graph=None):
        body = {'requestId': str(uuid4()), 'taskId': self.fixture['task'], 'inputs': {'text': 'edge-proof'}}
        if graph is not None:
            body['graph'] = graph
        events = []
        with self.http.stream('POST', service_url('gateway') + '/agent/api/lab/experiment/execute/stream',
                              headers=user_headers(self.fixture['alice']), json=body) as response:
            assert response.status_code == 200, response.status_code
            for line in response.iter_lines():
                if line.startswith('data:'):
                    events.append(json.loads(line[5:]))
        return events

    def await_audit(self, run_id):
        deadline = time.monotonic() + 20
        while time.monotonic() < deadline:
            if self.sql(f"SELECT count(*) FROM execution_trace WHERE id='{run_id}'") == '1':
                return
            time.sleep(.2)
        raise AssertionError('Missing audit for ' + run_id)

    def edges_and_execution(self):
        before = self.run()
        assert before[-1]['event'] == 'workflow_finished', before
        assert before[-1]['data']['outputs'] == {'result': 'before'}, before[-1]
        graph = branch_graph()
        graph['edges'][1]['target'] = 'after'
        graph['edges'][2]['target'] = 'before'
        saved = self.call('POST', '/agent/api/lab/experiment/workflow', user=self.fixture['alice'],
                          json={'userId': self.fixture['alice'], 'taskId': self.fixture['task'], 'graphData': graph})
        reloaded = self.call('GET', '/agent/api/lab/experiment/workflow/by-id/' + saved['id'], user=self.fixture['alice'])
        raw = reloaded['graphData']
        persisted = json.loads(raw) if isinstance(raw, str) else raw
        assert persisted['edges'] == graph['edges'] and persisted['nodes'] == branch_graph()['nodes']
        after = self.run()  # 不再传图，强制使用 PostgreSQL 中保存的连线。
        assert after[-1]['event'] == 'workflow_finished', after
        assert after[-1]['data']['outputs'] == {'result': 'after'}, after[-1]
        run_id = after[0]['data']['runId']
        self.await_audit(run_id)
        self.fixture['run'] = run_id
        self.call('GET', '/agent/api/executions/trace/' + run_id, user=self.fixture['bob'], status=403)
        self.call('GET', '/agent/api/executions/snapshots', params={'traceId': run_id}, user=self.fixture['bob'], status=403)
        self.call('GET', '/agent/api/executions/trace/' + run_id, user=self.fixture['alice'])
        self.check('saved_edges_control_native_execution', before=before[-1]['data']['outputs'],
                   after=after[-1]['data']['outputs'], nodes_unchanged=True, saved_graph_reloaded=True,
                   trace_and_snapshot_ownership_enforced=True)

    def knowledge(self):
        for name in ['alice', 'bob']:
            user = self.fixture[name]
            dataset = self.call('POST', '/agent/api/knowledge/student/datasets', user=user,
                                params={'userId': user}, json={'name': 'verification-' + uuid4().hex[:20],
                                                            'settings': {'indexingTechnique': 'economy'}})
            self.fixture['datasets'].append({'user': user, 'id': dataset['datasetId']})
            self.save()
        own, other = [item['id'] for item in self.fixture['datasets'][-2:]]
        alice = self.fixture['alice']
        self.call('GET', '/agent/api/knowledge/datasets/' + own, user=alice)
        for path in [f'/agent/api/knowledge/datasets/{other}', f'/agent/api/knowledge/datasets/{other}/documents']:
            self.call('GET', path, user=alice, status=403)  # 不传 userId，仍必须检查归属。
        bad_graph = {'nodes': [branch_graph()['nodes'][0],
                               {'id': 'knowledge', 'data': {
                                   'type': 'knowledge-retrieval', 'dataset_id': other,
                                   'query_variable_selector': ['start', 'text'],
                                   'retrieval': {'top_k': 1, 'search_method': 'full_text_search'}}},
                               {'id': 'end', 'data': {'type': 'end', 'outputs': [
                                   {'variable': 'hits', 'value_selector': ['knowledge', 'result']}]}}],
                     'edges': [{'source': 'start', 'target': 'knowledge'},
                               {'source': 'knowledge', 'target': 'end'}]}
        count_before = self.sql('SELECT count(*) FROM lab_workflow_run')
        rejected = self.run(graph=bad_graph)
        assert rejected[-1]['event'] == 'error' and not any(e['event'] == 'run_receipt' for e in rejected), rejected
        assert self.sql('SELECT count(*) FROM lab_workflow_run') == count_before
        self.sql(f"UPDATE student_dataset SET visibility='TEACHER_SHARED' WHERE dataset_id='{other}'")
        self.call('GET', '/agent/api/knowledge/datasets/' + other, user=alice)
        self.call('GET', '/agent/api/knowledge/datasets/' + other + '/documents', user=alice)
        self.check('knowledge_authorization_with_private_datasets', private_preview_denied_without_user_filter=True,
                   unauthorized_graph_rejected_before_admission=True, own_and_shared_preview_allowed=True)

    def knowledge_name_boundaries(self):
        # 名称仅要求在同一用户下唯一，两个学生可以分别拥有同名知识库。
        name = 'verify-' + uuid4().hex + 'x'
        assert len(name) == 40
        count_before = self.sql('SELECT count(*) FROM student_dataset')
        response = self.http.post(service_url('gateway') + '/agent/api/knowledge/student/datasets',
                                  headers=user_headers(self.fixture['alice']),
                                  params={'userId': self.fixture['alice']}, json={'name': name + 'x', 'settings': {'indexingTechnique': 'economy'}})
        body = response.json()
        assert body.get('error', {}).get('code') == 'bad_request' and '40' in body.get('message', ''), body
        assert self.sql('SELECT count(*) FROM student_dataset') == count_before
        ids = []
        for student in ['alice', 'bob']:
            user = self.fixture[student]
            dataset = self.call('POST', '/agent/api/knowledge/student/datasets', user=user,
                                params={'userId': user}, json={'name': name, 'settings': {'indexingTechnique': 'economy'}})
            self.fixture['datasets'].append({'user': user, 'id': dataset['datasetId']})
            self.save()
            ids.append(dataset['datasetId'])
            assert dataset['datasetName'] == name, dataset
            self.call('GET', '/agent/api/knowledge/datasets/' + dataset['datasetId'], user=user)
        assert ids[0] != ids[1]
        self.check('knowledge_name_length_boundary', limit=40, over_limit_rejected_without_insert=True,
                   same_name_for_different_students_allowed=True, distinct_datasets=True)

    def statistics(self):
        teacher = self.fixture['teacher']
        draft = self.create_task('统计草稿')
        removed = self.create_task('统计历史任务', published=True)
        self.call('POST', f"/agent/api/task/manage/{removed}/unpublish", user=teacher, role='teacher')
        user = self.fixture['alice']
        # 补入所有状态及已删除轨迹，验证聚合 SQL 的过滤条件与成功率分母。
        for status, deleted in [('SUCCEEDED', 0), ('FAILED', 0), ('STOPPED', 0), ('RUNNING', 0), ('FAILED', 1)]:
            self.sql(f"INSERT INTO execution_trace(id,user_id,task_id,status,execution_mode,parsed_logs,deleted) VALUES "
                     f"('{uuid4()}','{user}','{removed}','{status}','EXPERIMENT','{{}}',{deleted})")
        self.call('DELETE', f'/agent/api/task/manage/{removed}', user=teacher, role='teacher')
        self.call('GET', '/agent/api/execution-trace/teacher/overview', user=user, status=403)
        actual = self.call('GET', '/agent/api/execution-trace/teacher/overview', user=teacher, role='teacher', params={'days': 7})
        task_counts = self.rows("SELECT count(*) AS total,count(*) FILTER(WHERE publish_status='PUBLISHED') AS published FROM task_repository WHERE deleted=0")[0]
        counts = self.rows("SELECT count(*) AS total,count(*) FILTER(WHERE status='SUCCEEDED') AS succeeded,count(*) FILTER(WHERE status IN ('SUCCEEDED','FAILED','STOPPED')) AS finished FROM execution_trace WHERE deleted=0")[0]
        assert actual['taskCount'] == task_counts['total'] and actual['publishedCount'] == task_counts['published'], actual
        assert actual['totalRuns'] == counts['total'] and abs(actual['successRate'] - counts['succeeded']/counts['finished']) < 1e-9, actual
        dates = {row['date']: row['count'] for row in actual['dailyStats']}
        expected_dates = {row['date']: row['count'] for row in self.rows("SELECT to_char(created_at AT TIME ZONE 'Asia/Shanghai','YYYY-MM-DD') AS date,count(*) AS count FROM execution_trace WHERE deleted=0 GROUP BY 1")}
        assert all(count == expected_dates.get(day, 0) for day, count in dates.items()), (dates, expected_dates)
        assert actual['todayCount'] == dates[max(dates)], actual
        assert draft in {item['taskId'] for item in actual['tasks']}
        self.check('teacher_statistics_match_postgresql', tasks=actual['taskCount'], published=actual['publishedCount'],
                   total_runs=actual['totalRuns'], success_rate=actual['successRate'], today=actual['todayCount'],
                   drafts_counted=True, removed_task_history_counted=True, deleted_traces_excluded=True,
                   every_daily_bucket_matches=True)

    def statistics_boundaries(self):
        # 显式跨越本地日界线和 7 日窗口边界，避免所有样本都在今天时掩盖日期错误。
        today = datetime.now(timezone(timedelta(hours=8))).replace(hour=0, minute=0, second=0, microsecond=0)
        samples = [
            (today - timedelta(days=6, seconds=1), 'SUCCEEDED', 0),
            (today - timedelta(days=6), 'FAILED', 0),
            (today - timedelta(seconds=1), 'STOPPED', 0),
            (today, 'RUNNING', 0),
            (today + timedelta(seconds=1), 'UNKNOWN', 0),
            (today + timedelta(seconds=2), 'SUCCEEDED', 1),
        ]
        for created_at, status, deleted in samples:
            self.sql("INSERT INTO execution_trace(id,user_id,task_id,status,execution_mode,parsed_logs,deleted,created_at) VALUES "
                     f"('{uuid4()}','{self.fixture['alice']}','{self.fixture['task_ids'][-1]}',"
                     f"'{status}','EXPERIMENT','{{}}',{deleted},'{created_at.isoformat()}')")
        expected = {row['date']: row for row in self.rows("""
            SELECT to_char(created_at AT TIME ZONE 'Asia/Shanghai','YYYY-MM-DD') AS date,
                   count(*) AS count,count(*) FILTER(WHERE status='SUCCEEDED') AS succeeded,
                   count(*) FILTER(WHERE status='FAILED') AS failed,
                   count(*) FILTER(WHERE status='STOPPED') AS stopped
            FROM execution_trace WHERE deleted=0 GROUP BY 1
        """)}
        all_runs = sum(row['count'] for row in expected.values())
        succeeded = sum(row['succeeded'] for row in expected.values())
        finished = sum(row['succeeded'] + row['failed'] + row['stopped'] for row in expected.values())
        periods = []
        for days in [1, 7, 31]:
            actual = self.call('GET', '/agent/api/execution-trace/teacher/overview',
                               user=self.fixture['teacher'], role='teacher', params={'days': days})
            assert actual['totalRuns'] == all_runs
            assert abs(actual['successRate'] - succeeded / finished) < 1e-9
            assert len(actual['dailyStats']) == days
            for index, bucket in enumerate(actual['dailyStats']):
                day = (today - timedelta(days=days - index - 1)).date().isoformat()
                assert bucket['date'] == day
                for field in ['count', 'succeeded', 'failed', 'stopped']:
                    assert bucket[field] == expected.get(day, {}).get(field, 0), (days, bucket, expected)
            assert actual['todayCount'] == expected[today.date().isoformat()]['count']
            periods.append({'days': days, 'trend_runs': sum(row['count'] for row in actual['dailyStats'])})
        self.check('statistics_date_and_status_boundaries', total_runs=all_runs, success_rate=succeeded / finished,
                   periods=periods, midnight_buckets_match=True, running_and_unknown_excluded_from_success_rate=True)


if __name__ == '__main__':
    verification = AccessVerification()
    try:
        verification.accounts()
        verification.tasks_and_workflows()
        verification.edges_and_execution()
        verification.knowledge()
        verification.knowledge_name_boundaries()
        verification.statistics()
        verification.statistics_boundaries()
        verification.report['passed'] = True
    except Exception as error:
        verification.report['passed'] = False
        verification.report['failure'] = str(error)
        raise
    finally:
        verification.save()
