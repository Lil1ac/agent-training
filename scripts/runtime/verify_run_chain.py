"""真实 Dify + Lab + Execution 验证；仅连接显式指定的一次性 PostgreSQL 容器。"""

import argparse
import base64
import hashlib
import hmac
import json
import os
import subprocess
import time
from concurrent.futures import ThreadPoolExecutor
from copy import deepcopy
from pathlib import Path
from threading import Barrier
from uuid import uuid4

import httpx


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
            {'id': 'start', 'type': 'start', 'data': {'type': 'start', 'title': 'Start', 'variables': [
                {'variable': 'text', 'label': 'Text', 'type': 'text-input', 'required': True, 'max_length': 200}]}},
            {'id': 'end', 'type': 'end', 'data': {'type': 'end', 'title': 'End', 'outputs': [
                {'variable': 'result', 'value_selector': ['start', 'text'], 'value_type': 'string'}]}},
        ],
        'edges': [{'id': 'start-end', 'source': 'start', 'target': 'end', 'sourceHandle': 'source', 'targetHandle': 'target'}],
    }
    if delay:
        source['nodes'].insert(1, {'id': 'code', 'type': 'code', 'data': {
            'type': 'code', 'title': 'Code', 'code_language': 'python3',
            'code': f"import time\ndef main(text: str) -> dict:\n    time.sleep({delay})\n    return {{'answer': text}}\n",
            'variables': [{'variable': 'text', 'value_selector': ['start', 'text']}],
            'outputs': {'answer': {'type': 'string'}},
        }})
        source['nodes'][-1]['data']['outputs'][0]['value_selector'] = ['code', 'answer']
        source['edges'] = [dict(source['edges'][0], id='start-code', target='code'), dict(source['edges'][0], id='code-end', source='code')]
    return source


class Verification:
    def __init__(self, options):
        # 防止故障注入误连日常教学库。容器名必须是本验证工具专用前缀。
        assert options.postgres.startswith('agent-run-verification-'), 'A disposable verification database is required'
        self.options = options
        self.client = httpx.Client(base_url=options.lab, timeout=45, trust_env=False)
        self.task = str(uuid4())
        self.results = {'started_at': time.strftime('%Y-%m-%dT%H:%M:%S%z'), 'cases': [], 'batches': []}
        template = json.dumps({'graph': graph()}).replace("'", "''")
        self.sql(f"INSERT INTO task_repository(id,name,dify_app_mode,template_graph,standard_step_protocol,publish_status) VALUES ('{self.task}', 'run-chain-verification', 'workflow', '{template}'::jsonb, '{{}}', 'DRAFT')")
        self.publish_task(self.task)

    def publish_task(self, task_id):
        # 使用真实发布入口构造夹具，保证发布快照和指针的事务语义。
        from urllib.parse import urlsplit
        lab = urlsplit(self.options.lab)
        base = os.environ.get('AGENT_VERIFICATION_TASK_URL', f'{lab.scheme}://{lab.hostname}:{lab.port - 3}')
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
            if event['event'] == 'node_started' and event['data']['node_id'] == 'code':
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
        assert sum(any(e['event']=='workflow_started' for e in r['events']) for r in results)==1, results
        assert sum(r['events'][-1].get('code')=='run_in_progress' for r in results)==3, results
        run_id = ids.pop()
        self.wait(f"SELECT audit_delivered_at FROM lab_workflow_run WHERE id='{run_id}'", lambda r:r and r[0]['audit_delivered_at'])
        assert self.sql(f"SELECT count(*) FROM execution_trace WHERE id='{run_id}'")=='1'
        self.record('four_concurrent_duplicate_submissions', run_id=run_id, engine_starts=1, audit_rows=1)

    def disconnected(self):
        # 一：浏览器断开，Lab 仍能读取真实 Dify 终态并投递完整审计。
        httpx.post(self.options.proxy+'/_fault', json={'mode':'delay-first'}, trust_env=False).raise_for_status()
        body = self.request(delay=4)
        result = self.run(body, lambda event: False)
        assert [e['event'] for e in result['events']] == ['run_receipt'], result
        run_id = result['events'][0]['data']['runId']
        observed = self.wait(f"SELECT status,audit_delivered_at,stop_requested_at FROM lab_workflow_run WHERE id='{run_id}'", lambda r:r and r[0]['audit_delivered_at'])
        assert observed[0]['status'] == 'STOPPED' and observed[0]['stop_requested_at'], observed
        self.record('browser_disconnect_before_first_engine_event', run_id=run_id, result=observed[0]['status'], audit_delivered=True)

        # 二：引擎与 Lab 之间先断，确认缺失则 UNKNOWN；不生成假审计，也不重跑。
        httpx.post(self.options.proxy+'/_fault', json={'mode':'drop-before-first'}, trust_env=False).raise_for_status()
        body = self.request(delay=4)
        result = self.run(body)
        assert 'workflow_started' not in [e['event'] for e in result['events']], result
        run_id = result['events'][0]['data']['runId']
        self.wait(f"SELECT status,stop_dispatched_at FROM lab_workflow_run WHERE id='{run_id}'", lambda r:r and r[0]['status']=='UNKNOWN' and r[0]['stop_dispatched_at'])
        assert self.sql(f"SELECT count(*) FROM execution_trace WHERE id='{run_id}'") == '0'
        replay = self.run(body)
        assert replay['events'][-1]['code'] == 'run_result_unknown', replay
        evidence = httpx.get(self.options.proxy+'/_fault', trust_env=False).json()
        assert any(e['run_id']==run_id and e['forwarded_bytes_before_fault']==0 and e['upstream_received_bytes']>0 for e in evidence), evidence
        self.record('upstream_disconnect_before_first_engine_event', run_id=run_id, result='UNKNOWN', events=[e['event'] for e in result['events']], fault_evidence=evidence[-1])
        time.sleep(5)

    def capacity(self):
        engine = httpx.Client(base_url=self.options.engine, headers={
            'Authorization': 'Bearer '+os.environ['DIFY_SNAPSHOT_RUNTIME_TOKEN']}, trust_env=False, timeout=10)
        self.results['capacity_before'] = engine.get('/internal/agent-training/v1/engine/capacity').json()
        for concurrency in [1, 2, 4, 8, 16]:
            for repeat in range(3):
                bodies = [self.request(delay=1.5) for _ in range(concurrency)]
                barrier = Barrier(concurrency)
                started = time.perf_counter()
                with ThreadPoolExecutor(max_workers=concurrency) as pool:
                    results = list(pool.map(lambda b:self.run(b, barrier=barrier), bodies))
                elapsed = time.perf_counter()-started
                samples = []
                for body, result in zip(bodies, results):
                    final = result['events'][-1]
                    run_id = result['events'][0]['data']['runId']
                    if final['event'] == 'workflow_finished':
                        assert final['data']['status']=='succeeded' and final['data']['outputs']=={'result':body['inputs']['text']}, result
                        status = 'succeeded'
                    else:
                        assert final.get('code') == 'runtime_busy', result
                        status = 'runtime_busy'
                    samples.append({'run_id':run_id, 'status':status, 'elapsed_ms':result['elapsed_ms'], 'timings_ms':result['timings_ms']})
                assert len(set(s['run_id'] for s in samples))==concurrency
                succeeded = sum(s['status']=='succeeded' for s in samples)
                # 同时发出 HTTP 请求不保证同时到达准入点，连接排队可能分批进入。
                assert succeeded > 0, samples
                ids = ','.join("'"+s['run_id']+"'" for s in samples)
                self.wait(f"SELECT count(*) AS total FROM lab_workflow_run WHERE id IN ({ids}) AND audit_delivered_at IS NOT NULL", lambda r:r[0]['total']==succeeded)
                assert int(self.sql(f"SELECT count(*) FROM execution_snapshot WHERE execution_trace_id IN ({ids})")) == succeeded*3
                batch = {'concurrency':concurrency, 'repeat':repeat+1, 'succeeded':succeeded,
                         'rejected':concurrency-succeeded, 'elapsed_s':round(elapsed,3),
                         'success_per_second':round(succeeded/elapsed,3), 'samples':samples}
                self.results['batches'].append(batch)
                print('capacity', concurrency, repeat+1, succeeded, concurrency-succeeded, round(elapsed,3), flush=True)
        pending = int(self.sql(f"SELECT count(*) FROM lab_workflow_run WHERE task_id='{self.task}' AND audit_payload IS NOT NULL"))
        assert pending == 0
        self.record('capacity_no_pending_audit', pending=pending)
        self.results['capacity_after'] = engine.get('/internal/agent-training/v1/engine/capacity').json()
        assert self.results['capacity_after']['active'] == 0
        assert self.results['capacity_after']['peak'] <= self.results['capacity_after']['limit']
        assert self.results['capacity_after']['accepted']-self.results['capacity_before']['accepted'] == sum(b['succeeded'] for b in self.results['batches'])
        assert self.results['capacity_after']['rejected']-self.results['capacity_before']['rejected'] == sum(b['rejected'] for b in self.results['batches'])
        engine.close()


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--lab', default='http://127.0.0.1:18084')
    parser.add_argument('--postgres', required=True)
    parser.add_argument('--output', required=True)
    parser.add_argument('--proxy', default='http://127.0.0.1:15002')
    parser.add_argument('--engine', default='http://127.0.0.1:15001')
    parser.add_argument('--full', action='store_true')
    parser.add_argument('--capacity-only', action='store_true')
    parser.add_argument('--functional-only', action='store_true')
    options = parser.parse_args()
    verification = Verification(options)
    try:
        if options.capacity_only:
            verification.capacity()
        else:
            verification.baseline()
        if (options.full or options.functional_only) and not options.capacity_only:
            verification.concurrent_duplicate()
            verification.standard_submission()
            verification.stopped()
            verification.disconnected()
        if options.full and not options.capacity_only:
            verification.capacity()
        verification.results['passed'] = True
    except Exception as error:
        verification.results['passed'] = False
        verification.results['failure'] = str(error)
        raise
    finally:
        verification.save()
