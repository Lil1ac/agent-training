"""真实网关、PostgreSQL 与 Dify 联调；只向独立验证数据库写入教学数据。"""
from __future__ import annotations

import json
import os
import re
import secrets
import subprocess
import sys
import time
from copy import deepcopy
from datetime import datetime, timedelta, timezone
from pathlib import Path
from uuid import uuid4

import httpx

from verify_run_chain import user_headers

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / os.environ.get('AGENT_VERIFICATION_CACHE', '.cache/access-verification')
OFFSET = int(os.environ.get('AGENT_VERIFICATION_PORT_OFFSET', '10000'))


def branch_graph():
    # 两个结束节点保持不变，只改边即可观察实际执行走到 before 还是 after。
    return {'nodes': [
        {'id': 'start', 'type': 'custom', 'position': {'x': 50, 'y': 200},
         'data': {'type': 'start', 'title': '开始', 'variables': [
             {'variable': 'text', 'label': 'Text', 'type': 'text-input', 'required': True, 'max_length': 200}]}},
        *[{'id': name, 'type': 'custom', 'position': {'x': 450, 'y': y},
           'data': {'type': 'end', 'title': '结束 ' + name, 'outputs': [
               {'variable': name, 'value_selector': ['start', 'text'], 'value_type': 'string'}]}}
          for name, y in [('before', 70), ('after', 370)]]],
        'edges': [{'id': 'start-before', 'source': 'start', 'target': 'before',
                   'sourceHandle': 'source', 'targetHandle': 'target'}],
        'viewport': {'x': 0, 'y': 0, 'zoom': 1}}


class AccessVerification:
    def __init__(self):
        self.state = json.loads((CACHE / 'state.json').read_text(encoding='utf-8'))
        assert re.fullmatch(r'agent-run-verification-[0-9a-f]{8}', self.state['postgres'])
        os.environ['JWT_SECRET'] = self.state['jwt_secret']
        self.http = httpx.Client(timeout=40, trust_env=False)
        self.report = {'started_at': time.strftime('%Y-%m-%dT%H:%M:%S%z'), 'checks': []}
        self.fixture = {'datasets': [], 'task_ids': []}

    def url(self, port, path):
        return f'http://127.0.0.1:{port + OFFSET}{path}'

    def sql(self, statement):
        result = subprocess.run(['docker', 'exec', '-i', self.state['postgres'], 'psql', '-U', 'postgres',
                                 '-d', 'verification', '-At', '-v', 'ON_ERROR_STOP=1'],
                                input=statement, text=True, encoding='utf-8', capture_output=True)
        if result.returncode:
            raise RuntimeError('Verification SQL failed: ' + result.stderr)
        return result.stdout.strip()

    def rows(self, query):
        return json.loads(self.sql(f"SELECT coalesce(json_agg(t),'[]'::json) FROM ({query}) t"))

    def call(self, method, path, *, user=None, role='student', status=200, port=18080, headers=None, **kwargs):
        auth = user_headers(user, role) if user else {}
        auth.update(headers or {})
        response = self.http.request(method, self.url(port, path), headers=auth, **kwargs)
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
        self.call('GET', '/api/task/list', port=18081, status=401,
                  headers={'X-User-Id': alice, 'X-User-Role': 'admin'})
        self.call('GET', '/api/task/list', port=18081, user=alice, status=403,
                  headers={'X-User-Id': bob})
        self.call('GET', '/agent/api/execution-trace/teacher/overview', status=401,
                  headers=user_headers(alice, token_type='refresh'))
        self.call('GET', '/internal/tasks/summaries', port=18081, user=teacher, role='teacher', status=401)
        self.call('POST', '/internal/executions/save-trace', port=18083, status=401,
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
        with self.http.stream('POST', self.url(18080, '/agent/api/lab/experiment/execute/stream'),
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
        assert before[-1]['data']['outputs'] == {'before': 'edge-proof'}, before[-1]
        graph = branch_graph()
        graph['edges'] = [dict(graph['edges'][0], id='start-after', target='after')]
        saved = self.call('POST', '/agent/api/lab/experiment/workflow', user=self.fixture['alice'],
                          json={'userId': self.fixture['alice'], 'taskId': self.fixture['task'], 'graphData': graph})
        reloaded = self.call('GET', '/agent/api/lab/experiment/workflow/by-id/' + saved['id'], user=self.fixture['alice'])
        raw = reloaded['graphData']
        persisted = json.loads(raw) if isinstance(raw, str) else raw
        assert persisted['edges'] == graph['edges'] and persisted['nodes'] == branch_graph()['nodes']
        after = self.run()  # 不再传图，强制使用 PostgreSQL 中保存的连线。
        assert after[-1]['event'] == 'workflow_finished', after
        assert after[-1]['data']['outputs'] == {'after': 'edge-proof'}, after[-1]
        run_id = after[0]['data']['runId']
        self.await_audit(run_id)
        self.fixture['run'] = run_id
        self.call('GET', '/agent/api/executions/trace/' + run_id, user=self.fixture['bob'], status=403)
        self.call('GET', '/agent/api/executions/snapshots', params={'traceId': run_id}, user=self.fixture['bob'], status=403)
        self.call('GET', '/agent/api/executions/trace/' + run_id, user=self.fixture['alice'])
        self.check('saved_edges_control_real_dify_execution', before=before[-1]['data']['outputs'],
                   after=after[-1]['data']['outputs'], nodes_unchanged=True, saved_graph_reloaded=True,
                   trace_and_snapshot_ownership_enforced=True)

    def knowledge(self):
        for name in ['alice', 'bob']:
            user = self.fixture[name]
            dataset = self.call('POST', '/agent/api/knowledge/student/datasets', user=user,
                                params={'userId': user}, json={'name': 'verification-' + uuid4().hex[:20]})
            self.fixture['datasets'].append({'user': user, 'id': dataset['datasetId']})
            self.save()
        own, other = [item['id'] for item in self.fixture['datasets'][-2:]]
        alice = self.fixture['alice']
        self.call('GET', '/agent/api/knowledge/datasets/' + own, user=alice)
        for path in [f'/agent/api/knowledge/datasets/{other}', f'/agent/api/knowledge/datasets/{other}/documents']:
            self.call('GET', path, user=alice, status=403)  # 不传 userId，仍必须检查归属。
        bad_graph = branch_graph()
        bad_graph['nodes'].append({'id': 'knowledge', 'type': 'custom', 'position': {'x': 800, 'y': 500},
                                  'data': {'type': 'knowledge-retrieval', 'dataset_ids': [other],
                                           'query_variable_selector': ['start', 'text'], 'retrieval_mode': 'multiple'}})
        count_before = self.sql('SELECT count(*) FROM lab_workflow_run')
        rejected = self.run(graph=bad_graph)
        assert rejected[-1]['event'] == 'error' and not any(e['event'] == 'run_receipt' for e in rejected), rejected
        assert self.sql('SELECT count(*) FROM lab_workflow_run') == count_before
        self.sql(f"UPDATE student_dataset SET visibility='TEACHER_SHARED' WHERE dataset_id='{other}'")
        self.call('GET', '/agent/api/knowledge/datasets/' + other, user=alice)
        self.call('GET', '/agent/api/knowledge/datasets/' + other + '/documents', user=alice)
        self.check('knowledge_authorization_with_real_dify_datasets', private_preview_denied_without_user_filter=True,
                   unauthorized_graph_rejected_before_admission=True, own_and_shared_preview_allowed=True)

    def knowledge_name_boundaries(self):
        # 用相同的 40 字符名称触发真实工作区重名分支；平台展示名称应保持不变。
        name = 'verify-' + uuid4().hex + 'x'
        assert len(name) == 40
        count_before = self.sql('SELECT count(*) FROM student_dataset')
        response = self.http.post(self.url(18080, '/agent/api/knowledge/student/datasets'),
                                  headers=user_headers(self.fixture['alice']),
                                  params={'userId': self.fixture['alice']}, json={'name': name + 'x'})
        body = response.json()
        assert body.get('error', {}).get('code') == 'bad_request' and '40' in body.get('message', ''), body
        assert self.sql('SELECT count(*) FROM student_dataset') == count_before
        ids = []
        for student in ['alice', 'bob']:
            user = self.fixture[student]
            dataset = self.call('POST', '/agent/api/knowledge/student/datasets', user=user,
                                params={'userId': user}, json={'name': name})
            self.fixture['datasets'].append({'user': user, 'id': dataset['datasetId']})
            self.save()
            ids.append(dataset['datasetId'])
            assert dataset['datasetName'] == name, dataset
            self.call('GET', '/agent/api/knowledge/datasets/' + dataset['datasetId'], user=user)
        assert ids[0] != ids[1]
        self.check('knowledge_name_length_boundary', limit=40, over_limit_rejected_without_insert=True,
                   same_name_for_different_students_allowed=True, distinct_dify_datasets=True)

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

    def cleanup_datasets(self):
        fixture_path = CACHE / 'fixtures.json'
        self.fixture = json.loads(fixture_path.read_text(encoding='utf-8'))
        for item in self.fixture.get('datasets', []):
            self.sql(f"UPDATE student_dataset SET visibility='PRIVATE' WHERE dataset_id='{item['id']}'")
            self.call('DELETE', '/agent/api/knowledge/student/datasets/' + item['id'],
                      user=item['user'], params={'userId': item['user']})
        print('Removed only the Dify datasets created by this verification', flush=True)


if __name__ == '__main__':
    verification = AccessVerification()
    if sys.argv[1:] == ['cleanup-datasets']:
        verification.cleanup_datasets()
        raise SystemExit(0)
    if sys.argv[1:] in (['knowledge-boundaries'], ['statistics-boundaries']):
        verification.fixture = json.loads((CACHE / 'fixtures.json').read_text(encoding='utf-8'))
        verification.report = json.loads((CACHE / 'access-results.json').read_text(encoding='utf-8'))
        try:
            if sys.argv[1] == 'knowledge-boundaries':
                verification.knowledge_name_boundaries()
            else:
                verification.statistics_boundaries()
            verification.report['passed'] = len(verification.report['checks']) >= 6
            verification.report.pop('failure', None)
        except Exception as error:
            verification.report['passed'] = False
            verification.report['failure'] = str(error)
            raise
        finally:
            verification.save()
        raise SystemExit(0)
    try:
        verification.accounts()
        verification.tasks_and_workflows()
        verification.edges_and_execution()
        verification.knowledge()
        verification.statistics()
        verification.statistics_boundaries()
        verification.report['passed'] = True
    except Exception as error:
        verification.report['passed'] = False
        verification.report['failure'] = str(error)
        raise
    finally:
        verification.save()
