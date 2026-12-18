"""验证平台执行、停止与审计。故障注入仅允许使用临时测试库。"""

import argparse
import base64
import hashlib
import hmac
import json
import os
import re
import subprocess
import time
from concurrent.futures import ThreadPoolExecutor
from copy import deepcopy
from pathlib import Path
from threading import Barrier
from uuid import uuid4

import httpx


def verification_db():
    name = os.environ.get('AGENT_VERIFICATION_DB', '')
    if not re.fullmatch(r'agent-release-smoke-[0-9a-f]{32}', name):
        raise ValueError('请通过 local_environment.py 在一次性数据库中验收')
    return name


def service_url(name):
    verification_db()
    value = json.loads(os.environ['AGENT_VERIFICATION_URLS'])[name]
    if not re.fullmatch(r'http://127\.0\.0\.1:[1-9][0-9]{3,4}', value):
        raise ValueError('验收服务仅允许本机回环地址')
    return value


def user_headers(user_id, role='student', token_type='access'):
    """隔离验证环境也走真实 JWT 认证，不能再用用户头绕过服务鉴权。"""
    secret = os.environ['JWT_SECRET'].encode()
    if len(secret) < 32:
        raise ValueError('Verification JWT_SECRET must contain at least 32 bytes')
    bits = 512 if len(secret) >= 64 else 384 if len(secret) >= 48 else 256
    def encode(value):
        return base64.urlsafe_b64encode(value).rstrip(b'=').decode()
    now = int(time.time())
    header = encode(json.dumps({'alg': f'HS{bits}', 'typ': 'JWT'}).encode())
    payload = encode(json.dumps({'sub': user_id, 'username': 'verification', 'role': role,
                                 'type': token_type, 'scope': 'agent-training-internal' if token_type == 'service' else None, 'iat': now, 'exp': now + 900}).encode())
    signed = f'{header}.{payload}'
    signature = encode(hmac.new(secret, signed.encode(), getattr(hashlib, f'sha{bits}')).digest())
    return {'Authorization': f'Bearer {signed}.{signature}', 'X-User-Id': user_id}


def graph(delay=0):
    source = {
        'nodes': [
            {'id': 'start', 'data': {'type': 'start', 'title': 'Start', 'variables': [
                {'variable': 'text', 'label': 'Text', 'type': 'text-input', 'required': True, 'max_length': 200}]}},
            {'id': 'end', 'data': {'type': 'end', 'title': 'End', 'outputs': [
                {'variable': 'result', 'value_selector': ['start', 'text'], 'value_type': 'string'}]}},
        ],
        'edges': [{'id': 'start-end', 'source': 'start', 'target': 'end', 'port': 'source'}],
    }
    if delay:
        # 延迟只在测试进程的回环服务产生，不占用脚本沙箱或调用外部模型。
        source['nodes'].insert(1, {'id': 'hold', 'data': {
            'type': 'http-request', 'title': '延时回显', 'endpoint': 'delay',
            'arguments': {'text': {'ref': ['start', 'text']}, 'seconds': delay}
        }})
        source['nodes'][-1]['data']['outputs'][0]['value_selector'] = ['hold', 'body']
        source['edges'] = [dict(source['edges'][0], id='start-hold', target='hold'),
                           dict(source['edges'][0], id='hold-end', source='hold')]
    return source


class Verification:
    def __init__(self, options):
        # 防止故障注入误连日常教学库。容器名必须是本验证工具专用前缀。
        options.postgres = verification_db()
        options.lab = service_url("lab")
        self.options = options
        self.client = httpx.Client(base_url=options.lab, timeout=45, trust_env=False)
        self.task = str(uuid4())
        self.results = {'started_at': time.strftime('%Y-%m-%dT%H:%M:%S%z'), 'cases': [], 'batches': []}
        template = json.dumps({'graph': graph()}).replace("'", "''")
        self.sql(f"INSERT INTO task_repository(id,name,workflow_mode,template_graph,standard_step_protocol,publish_status) VALUES ('{self.task}', 'run-chain-verification', 'workflow', '{template}'::jsonb, '{{}}', 'DRAFT')")
        self.publish_task(self.task)

    def publish_task(self, task_id):
        # 使用真实发布入口构造夹具，保证发布快照和指针的事务语义。
        base = service_url('task')
        response = httpx.post(base + f'/api/task/manage/{task_id}/publish',
                              headers=user_headers(str(uuid4()), 'teacher'), timeout=20, trust_env=False)
        response.raise_for_status()
        assert response.json().get('code') == 200, response.text


    def sql(self, statement):
        result = subprocess.run(['docker', 'exec', '-i', self.options.postgres, 'psql', '-U', 'postgres', '-d', 'verification', '-At', '-v', 'ON_ERROR_STOP=1'], input=statement, text=True, encoding='utf-8', capture_output=True, check=True)
        return result.stdout.strip()

    def rows(self, query):
        return json.loads(self.sql(f'SELECT coalesce(json_agg(t),\'[]\'::json) FROM ({query}) t'))

    def request(self, user=None, delay=0, mode='experiment'):
        body = {'requestId': str(uuid4()), 'userId': user or str(uuid4()), 'taskId': self.task,
                'graph': graph(delay), 'inputs': {'text': 'proof-' + uuid4().hex[:12]}}
        response = self.client.post(f'/api/lab/{mode}/workflow', headers=user_headers(body['userId']), json={
            'userId': body['userId'], 'taskId': self.task, 'graphData': body['graph']})
        response.raise_for_status()
        assert response.json()['code'] == 200, response.text
        return body

    def run(self, body, on_event=None, barrier=None, mode='experiment', client=None):
        if barrier:
            barrier.wait(timeout=15)
        start = time.perf_counter()
        events, timings = [], {}
        with (client or self.client).stream('POST', f'/api/lab/{mode}/execute/stream', headers=user_headers(body['userId']), json=body) as response:
            response.raise_for_status()
            for line in response.iter_lines():
                if line.startswith('data:'):
                    event = json.loads(line[5:])
                    events.append(event)
                    timings.setdefault(event.get('event'), round((time.perf_counter()-start)*1000, 2))
                    if on_event and on_event(event) is False:
                        break
        return {'events': events, 'timings_ms': timings, 'elapsed_ms': round((time.perf_counter()-start)*1000, 2)}

    def wait(self, query, predicate, seconds=20):
        deadline = time.monotonic() + seconds
        while time.monotonic() < deadline:
            rows = self.rows(query)
            if predicate(rows):
                return rows
            time.sleep(.2)
        raise AssertionError({'query': query, 'last': rows})

    def record(self, name, **details):
        self.results['cases'].append({'name': name, **details})
        print(name, json.dumps(details, ensure_ascii=True), flush=True)

    def baseline(self):
        body = self.request()
        result = self.run(body)
        assert result['events'][-1].get('event') == 'workflow_finished', result
        run_id = result['events'][0]['data']['runId']
        assert result['events'][-1]['data']['outputs'] == {'result': body['inputs']['text']}, result
        self.wait(f"SELECT status,audit_delivered_at FROM lab_workflow_run WHERE id='{run_id}'", lambda r: r and r[0]['status']=='SUCCEEDED' and r[0]['audit_delivered_at'])
        replay = self.run(body)
        assert [e['event'] for e in replay['events']] == ['run_receipt', 'workflow_finished'], replay
        assert self.sql(f"SELECT count(*) FROM lab_workflow_run WHERE request_id='{body['requestId']}'") == '1'
        assert self.sql(f"SELECT count(*) FROM execution_trace WHERE id='{run_id}'") == '1'
        self.record('success_and_duplicate', timings_ms=result['timings_ms'], run_id=run_id,
                    snapshots=int(self.sql(f"SELECT count(*) FROM execution_snapshot WHERE execution_trace_id='{run_id}'")))

        # 测试库约束模拟 Execution 持久化失败，始终在 finally 解除。
        self.sql(f"ALTER TABLE execution_trace ADD CONSTRAINT verification_audit_failure CHECK(task_id <> '{self.task}') NOT VALID")
        try:
            old = self.request(user=body['userId'])
            old_result = self.run(old)
            old_id = old_result['events'][0]['data']['runId']
            self.wait(f"SELECT status,audit_attempts,audit_payload FROM lab_workflow_run WHERE id='{old_id}'", lambda r:r and r[0]['status']=='SUCCEEDED' and r[0]['audit_attempts']>0 and r[0]['audit_payload'])
        finally:
            self.sql('ALTER TABLE execution_trace DROP CONSTRAINT verification_audit_failure')
        # 延后旧运行的投递，制造同图版本下的新结果先到。
        self.sql(f"UPDATE lab_workflow_run SET audit_next_at=CURRENT_TIMESTAMP+INTERVAL '10 seconds' WHERE id='{old_id}'")
        newer = self.run(self.request(user=body['userId']))
        new_id = newer['events'][0]['data']['runId']
        self.wait(f"SELECT last_run_id FROM student_workflow WHERE user_id='{body['userId']}'", lambda r:r and r[0]['last_run_id']==new_id)
        recovered = time.perf_counter()
        self.sql(f"UPDATE lab_workflow_run SET audit_next_at=CURRENT_TIMESTAMP WHERE id='{old_id}'")
        self.wait(f"SELECT audit_delivered_at FROM lab_workflow_run WHERE id='{old_id}'", lambda r:r and r[0]['audit_delivered_at'])
        assert self.sql(f"SELECT last_run_id FROM student_workflow WHERE user_id='{body['userId']}'") == new_id
        self.record('audit_retry_and_late_pointer', recovery_ms=round((time.perf_counter()-recovered)*1000,2))

    def save(self):
        Path(self.options.output).parent.mkdir(parents=True, exist_ok=True)
        Path(self.options.output).write_text(json.dumps(self.results, indent=2, ensure_ascii=False), encoding='utf-8')

    def stopped(self):
        body = self.request(delay=4)
        stop = {}

        def on_event(event):
            if event['event'] == 'run_receipt':
                stop['run_id'] = event['data']['runId']
            if event['event'] == 'node_started' and event['data']['node_id'] == 'hold':
                denied = self.client.post(f"/api/lab/experiment/runs/{stop['run_id']}/stop", headers=user_headers(str(uuid4())))
                assert denied.json()['code'] != 200, denied.text
                stop['started'] = time.perf_counter()
                accepted = self.client.post(f"/api/lab/experiment/runs/{stop['run_id']}/stop", headers=user_headers(body['userId'])).json()
                assert accepted['code'] == 200, accepted
                assert accepted['data']['stopRequested'] is True, accepted
                # 接口成功不是终态确认。
                assert accepted['data']['status'] == 'RUNNING', accepted
                stop['accept_ms'] = round((time.perf_counter()-stop['started'])*1000,2)

        result = self.run(body, on_event)
        final = result['events'][-1]
        assert final['event'] == 'workflow_finished' and final['data']['status'] == 'stopped', result
        terminal_ms = round((time.perf_counter()-stop['started'])*1000,2)
        run_id = stop['run_id']
        self.wait(f"SELECT status,audit_delivered_at FROM lab_workflow_run WHERE id='{run_id}'", lambda r:r and r[0]['status']=='STOPPED' and r[0]['audit_delivered_at'])
        assert self.sql(f"SELECT status FROM execution_trace WHERE id='{run_id}'") == 'STOPPED'
        self.record('active_stop', accept_ms=stop['accept_ms'], confirm_ms=terminal_ms, run_id=run_id)

    def standard_submission(self):
        body = self.request(mode='standard')
        self.client.get('/api/lab/standard/view', headers=user_headers(body['userId']), params={'userId':body['userId'], 'taskId':self.task}).raise_for_status()
        result = self.run(body, mode='standard')
        run_id = result['events'][0]['data']['runId']
        assert result['events'][-1]['data']['status'] == 'succeeded'
        changed = deepcopy(body['graph'])
        changed['nodes'][-1]['data']['title'] = 'Changed'
        url = '/api/lab/standard/submit?taskId='+self.task
        denied = self.client.post(url, headers=user_headers(body['userId']), json=changed).json()
        assert denied['code'] != 200, denied
        accepted = self.client.post(url, headers=user_headers(body['userId']), json=body['graph']).json()
        assert accepted['code'] == 200, accepted
        record = self.rows(f"SELECT submitted_run_id,graph_revision,status FROM student_workflow WHERE user_id='{body['userId']}' AND mode='standard'")[0]
        assert record['submitted_run_id']==run_id and record['status']=='SUBMITTED', record
        self.record('standard_submission_version_and_result', **record)

    def concurrent_duplicate(self):
        body = self.request(delay=1.5)
        barrier = Barrier(4)
        with ThreadPoolExecutor(max_workers=4) as pool:
            results = list(pool.map(lambda _:self.run(body, barrier=barrier), range(4)))
        ids = {r['events'][0]['data']['runId'] for r in results}
        assert len(ids) == 1, results
        # 订阅者可能重放同一份事件。引擎实际启动次数以持久化的启动事件为准。
        terminal = [reply['events'][-1] for reply in results]
        assert all(e['event'] == 'workflow_finished' and e['data']['outputs'] == {'result': body['inputs']['text']}
                   for e in terminal), terminal
        run_id = ids.pop()
        saved = self.wait(f"""
            SELECT r.id AS run_id, r.audit_delivered_at,
                   (SELECT count(*) FROM lab_run_queue_event WHERE run_id=r.id AND event_type='workflow_started') AS engine_starts,
                   (SELECT count(*) FROM execution_trace WHERE id=r.id) AS audit_rows
            FROM lab_workflow_run r WHERE request_id='{body["requestId"]}'
            """, lambda rows: rows and rows[0]['audit_delivered_at'])
        assert len(saved) == 1 and saved[0]['run_id'] == run_id, saved
        assert saved[0]['engine_starts'] == saved[0]['audit_rows'] == 1, saved
        self.record('four_concurrent_duplicate_submissions', **saved[0])

    def disconnected(self):
        # 客户端提前断开后，由 Lab 确认终态并投递审计。
        body = self.request(delay=4)
        result = self.run(body, lambda event: not (event['event'] == 'node_started' and event['data']['node_id'] == 'hold'))
        assert result['events'][-1]['event'] == 'node_started', result
        run_id = result['events'][0]['data']['runId']
        observed = self.wait(f"SELECT status,audit_delivered_at,stop_requested_at FROM lab_workflow_run WHERE id='{run_id}'", lambda r:r and r[0]['audit_delivered_at'])
        assert observed[0]['status'] == 'STOPPED' and observed[0]['stop_requested_at'], observed
        self.record('disconnect_after_node_started', run_id=run_id, result=observed[0]['status'], audit_delivered=True)

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', required=True)
    options = parser.parse_args()
    verification = Verification(options)
    try:
        verification.baseline()
        verification.concurrent_duplicate()
        verification.standard_submission()
        verification.stopped()
        verification.disconnected()
        verification.results['passed'] = True
    except Exception as error:
        verification.results['passed'] = False
        verification.results['failure'] = str(error)
        raise
    finally:
        verification.save()
