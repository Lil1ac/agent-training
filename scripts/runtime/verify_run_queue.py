"""双 Lab、真实 Dify 的队列对照；只允许 local_environment 创建的一次性数据库。"""
import argparse
import json
import math
import os
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from threading import Barrier
from copy import deepcopy

import httpx
from verify_run_chain import Verification, user_headers


def percentile(values, p=0.95):
    return round(sorted(values)[max(0, math.ceil(len(values) * p) - 1)], 2) if values else None


def stream_outcome(body, reply):
    request_id = body['requestId']
    events = reply['events']
    assert events and events[0].get('event') == 'run_receipt', (request_id, reply)
    run_id = events[0]['data']['runId']
    final = events[-1]
    starts = sum(event.get('event') == 'workflow_started' for event in events)
    if final.get('event') == 'workflow_finished' and final['data']['status'] == 'succeeded':
        assert starts == 1 and final['data']['outputs'] == {'result': body['inputs']['text']}, (request_id, reply)
        return {'request_id': request_id, 'id': run_id, 'status': 'SUCCEEDED', 'terminal_code': None}
    # 压测只把引擎启动前明确返回的容量拒绝计入拒绝率。
    assert starts == 0 and final.get('event') == 'error' and final.get('code') == 'runtime_busy', (request_id, reply)
    return {'request_id': request_id, 'id': run_id, 'status': 'FAILED', 'terminal_code': 'runtime_busy'}


def verify_batch_runs(outcomes, runs):
    by_request = {run['request_id']: run for run in runs}
    assert len(by_request) == len(runs) == len(outcomes), runs
    assert len({outcome['id'] for outcome in outcomes}) == len(outcomes), outcomes
    # 对每个请求核对 SSE 回执、运行单、终态和审计。仅核对汇总会漏掉错配。
    for outcome in outcomes:
        run = by_request.get(outcome['request_id'])
        assert run and all(run[key] == value for key, value in outcome.items()), (outcome, run)
        succeeded = outcome['status'] == 'SUCCEEDED'
        assert bool(run['audit_delivered_at']) == succeeded, (outcome, run)
        assert run['audit_rows'] == int(succeeded), (outcome, run)
        assert run['audit_status'] == ('SUCCEEDED' if succeeded else None), (outcome, run)


class QueueVerification(Verification):
    def __init__(self, options):
        super().__init__(options)
        self.peers = [self.client, httpx.Client(base_url=options.peer, timeout=90, trust_env=False)]
        self.results['mode'] = options.mode

    def stream(self, body, peer=0, barrier=None, callback=None):
        if barrier:
            barrier.wait(timeout=30)
        started = time.perf_counter()
        events = []
        first = None
        with self.peers[peer].stream('POST', '/api/lab/experiment/execute/stream',
                                    headers=user_headers(body['userId']), json=body) as response:
            if 'text/event-stream' not in response.headers.get('content-type', ''):
                return {'events': [], 'error': json.loads(response.read()),
                        'elapsed_ms': (time.perf_counter() - started) * 1000}
            response.raise_for_status()
            for line in response.iter_lines():
                if line.startswith('data:'):
                    event = json.loads(line[5:])
                    first = first or (time.perf_counter() - started) * 1000
                    events.append(event)
                    if callback and callback(event) is False:
                        break
        return {'events': events, 'first_event_ms': first,
                'elapsed_ms': round((time.perf_counter() - started) * 1000, 2)}

    def stats(self):
        return self.rows("SELECT xact_commit,xact_rollback,blks_read,blks_hit,tup_inserted,tup_updated,tup_deleted,temp_bytes,deadlocks FROM pg_stat_database WHERE datname='verification'")[0]

    def capacity(self):
        for count in [8, 16]:
            for iteration in range(3):
                bodies = [self.request(delay=1.5) for _ in range(count)]
                barrier = Barrier(count)
                before = self.stats()
                started = time.perf_counter()
                with ThreadPoolExecutor(max_workers=count) as pool:
                    futures = [pool.submit(self.stream, body, index % 2, barrier) for index, body in enumerate(bodies)]
                    replies = [future.result(timeout=90) for future in futures]
                elapsed = time.perf_counter() - started
                outcomes = [stream_outcome(body, reply) for body, reply in zip(bodies, replies)]
                errors = [outcome['terminal_code'] for outcome in outcomes if outcome['terminal_code']]
                success = count - len(errors)
                ids = ','.join("'" + body['requestId'] + "'" for body in bodies)
                runs = self.wait(f"""
                    SELECT r.request_id, r.id, r.status, r.dispatch_attempts,
                           extract(epoch FROM (r.dispatched_at - r.created_at)) * 1000 AS queue_wait_ms,
                           r.terminal_event->>'code' AS terminal_code, r.audit_delivered_at,
                           CASE WHEN t.id IS NULL THEN 0 ELSE 1 END AS audit_rows, t.status AS audit_status
                    FROM lab_workflow_run r LEFT JOIN execution_trace t ON t.id = r.id
                    WHERE r.request_id IN ({ids})
                    """, lambda rows: len(rows) == count and all(r['terminal_code'] or r['audit_delivered_at'] for r in rows))
                verify_batch_runs(outcomes, runs)
                time.sleep(1.1)  # pg_stat_database 统计按后端周期刷新，口径包含相同采样等待。
                after = self.stats()
                sample = {'clients': count, 'round': iteration + 1, 'success': success,
                          'rejected': count - success, 'error_codes': errors, 'elapsed_seconds': round(elapsed, 3),
                          'first_event_p95_ms': percentile([r['first_event_ms'] for r in replies if r.get('first_event_ms')]),
                          'completion_p95_ms': percentile([r['elapsed_ms'] for r in replies]),
                          'queue_wait_p95_ms': percentile([float(r['queue_wait_ms']) for r in runs if r['queue_wait_ms'] is not None]),
                          'db_delta': {key: after[key] - before[key] for key in before}, 'runs': runs}
                self.results['batches'].append(sample)
                self.save()
                print(json.dumps({key: value for key, value in sample.items() if key != 'runs'}), flush=True)
                if self.options.mode == 'queued':
                    assert success == count and all(r['dispatch_attempts'] == 1 for r in runs), sample
                else:
                    assert all(r['dispatch_attempts'] == 0 for r in runs), sample

    def functional(self):
        # 两个入口重复提交同一请求；均能观察完整流，但只执行、审计一次。
        body = self.request(delay=1.5)
        barrier = Barrier(2)
        with ThreadPoolExecutor(max_workers=2) as pool:
            replies = [pool.submit(self.stream, body, peer, barrier) for peer in range(2)]
            replies = [future.result() for future in replies]
        run_ids = {reply['events'][0]['data']['runId'] for reply in replies}
        assert len(run_ids) == 1, replies
        run_id = run_ids.pop()
        assert all(reply['events'][-1]['data']['status'] == 'succeeded' for reply in replies), replies
        persisted = self.wait(f"SELECT dispatch_attempts,audit_delivered_at,(SELECT count(*) FROM execution_trace WHERE id='{run_id}') AS audits FROM lab_workflow_run WHERE id='{run_id}'",
                              lambda rows: rows[0]['audit_delivered_at'])[0]
        assert persisted['dispatch_attempts'] == persisted['audits'] == 1, persisted
        self.record('same_request_two_lab_instances', run_id=run_id, **persisted)

        # 占满执行槽，再通过另一实例取消正在等待的请求。
        blockers = [self.request(delay=4) for _ in range(4)]
        ready = Barrier(4)
        with ThreadPoolExecutor(max_workers=5) as pool:
            jobs = [pool.submit(self.stream, body, i % 2, ready) for i, body in enumerate(blockers)]
            self.wait("SELECT count(*) AS n FROM lab_workflow_run WHERE status='RUNNING'", lambda rows: rows[0]['n'] == 4)
            cancelled = self.request()
            proof = {}
            def cancel(event):
                if event['event'] == 'run_receipt' and not proof:
                    proof['id'] = event['data']['runId']
                    proof['initial_status'] = event['data']['status']
                    assert proof['initial_status'] == 'QUEUED', proof
                    reply = self.peers[1].post(f"/api/lab/experiment/runs/{proof['id']}/stop", headers=user_headers(cancelled['userId'])).json()
                    assert reply['code'] == 200 and reply['data']['status'] == 'STOPPED', reply
            result = self.stream(cancelled, callback=cancel)
            assert result['events'][-1]['data']['reason'] == 'queue_cancelled', result
            row = self.rows(f"SELECT dispatch_attempts,(SELECT count(*) FROM execution_trace WHERE id='{proof['id']}') AS audits FROM lab_workflow_run WHERE id='{proof['id']}'")[0]
            assert row == {'dispatch_attempts': 0, 'audits': 0}, row
            self.record('queued_cancel_from_other_lab', **proof, **row)

            disconnected = self.request()
            left = self.stream(disconnected, callback=lambda event: False)
            left_id = left['events'][0]['data']['runId']
            row = self.wait(f"SELECT status,dispatch_attempts FROM lab_workflow_run WHERE id='{left_id}'",
                            lambda rows: rows[0]['status'] == 'STOPPED')[0]
            assert row['dispatch_attempts'] == 0, row
            self.record('queued_browser_disconnect', **row)

            frozen = self.request()
            edited = {}
            def edit_draft(event):
                if event['event'] == 'run_receipt' and not edited:
                    edited['run_id'] = event['data']['runId']
                    assert event['data']['status'] == 'QUEUED', event
                    changed = deepcopy(frozen['graph'])
                    changed['nodes'][-1]['data']['outputs'][0]['variable'] = 'changed_result'
                    reply = self.peers[1].post('/api/lab/experiment/workflow', headers=user_headers(frozen['userId']),
                                              json={'taskId': self.task, 'userId': frozen['userId'], 'graphData': changed}).json()
                    assert reply['code'] == 200, reply
            result = self.stream(frozen, callback=edit_draft)
            assert result['events'][-1]['data']['outputs'] == {'result': frozen['inputs']['text']}, result
            self.wait(f"SELECT audit_delivered_at FROM lab_workflow_run WHERE id='{edited['run_id']}'", lambda rows: rows[0]['audit_delivered_at'])
            row = self.rows(f"SELECT r.graph_revision AS run_revision,w.graph_revision AS draft_revision,w.last_run_id FROM lab_workflow_run r JOIN student_workflow w ON w.id=r.progress_id WHERE r.id='{edited['run_id']}'")[0]
            assert row['draft_revision'] > row['run_revision'] and row['last_run_id'] is None, row
            self.record('queued_graph_frozen_and_old_result_not_promoted', **row)
            for job in jobs:
                assert job.result()['events'][-1]['data']['status'] == 'succeeded'
        self.stopped()
        self.standard_submission()
        self.save()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--state', required=True)
    parser.add_argument('--mode', choices=['direct', 'queued'], required=True)
    parser.add_argument('--lab', default='http://127.0.0.1:20084')
    parser.add_argument('--peer', default='http://127.0.0.1:20085')
    parser.add_argument('--output', required=True)
    parser.add_argument('--functional-only', action='store_true')
    options = parser.parse_args()
    if not __debug__:
        parser.error('Queue verification requires Python assertions enabled')
    if options.functional_only and options.mode == 'direct':
        parser.error('--functional-only requires --mode queued')
    state = json.loads(Path(options.state).read_text(encoding='utf-8-sig'))
    options.postgres = state['postgres']
    os.environ['JWT_SECRET'] = state['jwt_secret']
    verification = QueueVerification(options)
    try:
        if options.mode == 'queued':
            verification.functional()
        if not options.functional_only:
            verification.capacity()
        verification.results['passed'] = True
    except Exception as error:
        verification.results['passed'] = False
        verification.results['failure'] = str(error)
        raise
    finally:
        verification.save()
        for client in verification.peers:
            client.close()


if __name__ == '__main__':
    main()
