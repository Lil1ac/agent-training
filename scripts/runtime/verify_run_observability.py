"""在隔离双 Lab 上比较代码图与混合 LLM 负载，保存脱敏的分阶段耗时。"""

import argparse
from concurrent.futures import ThreadPoolExecutor, wait
from datetime import datetime
import json
import os
from pathlib import Path
import re
from threading import Barrier
import time

import httpx

from uuid import uuid4

from verify_run_chain import Verification, user_headers
from verify_run_queue import percentile


def model_graph(graph, provider, model, long):
    """复用 start → middle → end 结构，使用少量合成输入和有限输出。"""
    node = graph['nodes'][1]
    node.update(type='llm', data={
        'type': 'llm', 'title': 'Model',
        'model': {'provider': provider, 'name': model, 'mode': 'chat',
                  'completion_params': {'temperature': 0, 'max_tokens': 160 if long else 24}},
        'prompt_template': [{'role': 'user', 'text': (
            ('Write twelve short numbered reminders for a classroom exercise. ' if long
             else 'Write one short sentence acknowledging the exercise. ')
            + 'Exercise marker: {{#start.text#}}')}],
        'context': {'enabled': False, 'variable_selector': []}, 'vision': {'enabled': False},
    })
    graph['nodes'][-1]['data']['outputs'][0]['value_selector'] = [node['id'], 'text']


def phase_summary(samples):
    groups = {}
    for kind in sorted({sample['kind'] for sample in samples}):
        rows = [sample for sample in samples if sample['kind'] == kind and sample['verified']]
        summary = {'verified': len(rows)}
        for name in ('receipt_ms', 'client_workflow_started_ms', 'client_finished_ms', 'queue_wait_ms',
                     'start_relay_ms', 'engine_ms', 'node_ms', 'audit_lag_ms'):
            values = [row[name] for row in rows if row.get(name) is not None]
            summary[name] = {'n': len(values), 'p50': percentile(values, .50), 'p95': percentile(values)}
        groups[kind] = summary
    return groups


class ObservabilityVerification(Verification):
    def __init__(self, options):
        super().__init__(options)
        self.admin_id = str(uuid4())

    def snapshot(self):
        response = httpx.get(self.options.management + '/actuator/workflowruns',
                             headers=user_headers(self.admin_id, 'admin'), timeout=3, trust_env=False)
        response.raise_for_status()
        body = response.json()
        # Lab 的全局响应处理也会包装 Actuator 的 JSON。
        return body['data'] if body.get('code') == 200 else body

    def sample(self, body, kind, client, barrier):
        try:
            reply = self.run(body, barrier=barrier, client=client)
        except (httpx.HTTPError, ValueError) as error:
            return {'kind': kind, 'stream_error': type(error).__name__, 'output_verified': False}
        events = reply['events']
        terminal = next((e['data'] for e in events if e.get('event') == 'workflow_finished'), {})
        middle = next((e['data'] for e in events if e.get('event') == 'node_finished'
                       and e['data'].get('node_id') == 'code'), {})
        value = (terminal.get('outputs') or {}).get('result')
        verified = (value == body['inputs']['text'] if kind == 'code' else
                    isinstance(value, str) and bool(value.strip()) and middle.get('node_type') == 'llm'
                    and value == (middle.get('outputs') or {}).get('text'))
        timings = reply['timings_ms']
        data = {
            'kind': kind, 'receipt_ms': timings.get('run_receipt'),
            'client_workflow_started_ms': timings.get('workflow_started'),
            'client_finished_ms': timings.get('workflow_finished'),
            'engine_status': terminal.get('status'), 'output_verified': verified,
            'output_chars': len(value) if isinstance(value, str) else None,
            'tokens': terminal.get('total_tokens'),
        }
        for name, source in (('engine_ms', terminal), ('node_ms', middle)):
            seconds = source.get('elapsed_time')
            data[name] = round(seconds * 1000, 2) if isinstance(seconds, (int, float)) else None
        return data

    def batch(self, name, kinds, peer):
        bodies = [self.request(delay=.3) for _ in kinds]
        for body, kind in zip(bodies, kinds):
            if kind != 'code':
                model_graph(body['graph'], self.options.provider, self.options.model, kind == 'llm_long')
        barrier = Barrier(len(bodies))
        started = time.monotonic()
        snapshots = [{'elapsed_ms': 0, **self.snapshot()}]
        with ThreadPoolExecutor(max_workers=len(bodies)) as pool:
            # 第二组对换入口，避免模型请求集中在同一个 Lab。
            futures = [pool.submit(self.sample, body, kind, self.client if (i + i // 4) % 2 == 0 else peer, barrier)
                       for i, (body, kind) in enumerate(zip(bodies, kinds))]
            while wait(futures, timeout=1.05).not_done:
                snapshots.append({'elapsed_ms': round((time.monotonic() - started) * 1000), **self.snapshot()})
            samples = [future.result() for future in futures]

        # 以请求 ID 关联独立数据库的运行单，等待审计提交并校验唯一轨迹。
        ids = ','.join("'" + body['requestId'] + "'" for body in bodies)
        query = f"""SELECT r.request_id, r.id AS run_id, r.status, r.dispatch_attempts,
            round(extract(epoch FROM (r.dispatched_at - r.created_at))*1000, 2) AS queue_wait_ms,
            round(extract(epoch FROM (event.created_at - r.dispatched_at))*1000, 2) AS start_relay_ms,
            round(extract(epoch FROM (r.audit_delivered_at - r.finished_at))*1000, 2) AS audit_lag_ms,
            (SELECT count(*) FROM execution_trace WHERE id=r.id) AS traces,
            (SELECT count(*) FROM execution_snapshot WHERE execution_trace_id=r.id) AS snapshots
            FROM lab_workflow_run r LEFT JOIN LATERAL (
                SELECT created_at FROM lab_run_queue_event WHERE run_id=r.id
                  AND (event_type='workflow_started' OR
                       (event_type IS NULL AND data::jsonb->>'event'='workflow_started'))
                ORDER BY id LIMIT 1
            ) event ON true WHERE r.request_id IN ({ids})"""
        try:
            rows = self.wait(query, lambda records: len(records) == len(bodies)
                             and all(row['audit_lag_ms'] is not None or row['status'] in ('FAILED', 'STOPPED', 'UNKNOWN')
                                     for row in records), seconds=15)
        except AssertionError:
            rows = self.rows(query)
        by_request = {row['request_id']: row for row in rows}
        for body, sample in zip(bodies, samples):
            sample.update(by_request.get(body['requestId'], {}))
            sample['verified'] = (sample.get('engine_status') == 'succeeded' and sample['output_verified']
                                  and sample.get('status') == 'SUCCEEDED' and sample.get('dispatch_attempts') == 1
                                  and sample.get('traces') == 1 and sample.get('snapshots') == 3
                                  and all(sample.get(name) is not None for name in (
                                      'queue_wait_ms', 'start_relay_ms', 'engine_ms', 'node_ms', 'audit_lag_ms',
                                      'receipt_ms', 'client_workflow_started_ms', 'client_finished_ms')))
        batch = {'name': name, 'samples': samples, 'summary': phase_summary(samples),
                 'peak_sampled_waiting': max(row['queued'] + row['claimed'] for row in snapshots),
                 'peak_sampled_active': max(row['claimed'] + row['running'] for row in snapshots),
                 'snapshots': snapshots}
        self.results['batches'].append(batch)
        self.save()
        print(json.dumps({'batch': name, 'summary': batch['summary'], 'verified': sum(s['verified'] for s in samples)}),
              flush=True)
        if not all(sample['verified'] for sample in samples):
            raise AssertionError('Stream, phase timing or audit did not verify. Inspect the saved report and isolated logs.')

    def verify_audit_snapshot(self):
        """只在一次性库暂时拒绝测试任务的轨迹写入，验证积压读数和恢复。"""
        body = self.request(delay=.3)
        self.sql(f"ALTER TABLE execution_trace ADD CONSTRAINT observability_audit_failure "
                 f"CHECK(task_id <> '{self.task}') NOT VALID")
        try:
            reply = self.run(body)
            assert any(event.get('event') == 'workflow_finished' and event['data']['status'] == 'succeeded'
                       for event in reply['events'])
            pending = self.snapshot()
            assert pending['auditPending'] == 1 and pending['oldestAuditMs'] > 0, pending
        finally:
            self.sql('ALTER TABLE execution_trace DROP CONSTRAINT observability_audit_failure')
        rows = self.wait(f"SELECT audit_delivered_at IS NOT NULL AS delivered FROM lab_workflow_run "
                         f"WHERE request_id='{body['requestId']}'", lambda data: data and data[0]['delivered'])
        assert rows[0]['delivered']
        self.record('audit_backlog_and_recovery', pending=pending, delivered=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--state', type=Path, required=True)
    parser.add_argument('--lab', required=True)
    parser.add_argument('--peer', required=True)
    parser.add_argument('--management', required=True)
    parser.add_argument('--provider', required=True)
    parser.add_argument('--model', required=True)
    parser.add_argument('--rounds', type=int, choices=(1, 2, 3), default=1)
    parser.add_argument('--smoke', action='store_true', help='Only one short real model run')
    parser.add_argument('--output', type=Path, required=True)
    options = parser.parse_args()
    for url in (options.lab, options.peer, options.management):
        if not re.fullmatch(r'http://127\.0\.0\.1:[1-9][0-9]{3,4}', url) or url.endswith(':8084'):
            parser.error('Use the isolated loopback Lab and management ports')
    state = json.loads(options.state.read_text(encoding='utf-8'))
    options.postgres = state.get('postgres', '')
    if not re.fullmatch(r'agent-run-verification-[0-9a-f]{8}', options.postgres) or 'lab-peer' not in state.get('pids', {}):
        parser.error('Start a disposable dual Lab verification environment first')
    os.environ['JWT_SECRET'] = state['jwt_secret']
    verification = ObservabilityVerification(options)
    verification.results.update(model=options.model, provider=options.provider, started_at=datetime.now().astimezone().isoformat(),
                                workload='smoke' if options.smoke else '8-code vs 4-code + 2-short-model + 2-long-model',
                                rounds=1 if options.smoke else options.rounds, passed=False)
    try:
        initial = verification.snapshot()
        if initial['scope'] != 'shared_database' or any(initial[k] for k in ('queued', 'claimed', 'running', 'auditPending')):
            raise AssertionError('Expected an idle disposable database')
        with httpx.Client(base_url=options.peer, timeout=90, trust_env=False) as peer:
            if options.smoke:
                verification.batch('smoke', ['llm_short'], peer)
            else:
                for i in range(1, options.rounds + 1):
                    verification.batch(f'control_{i}', ['code'] * 8, peer)
                    verification.batch(f'mixed_{i}', ['code', 'llm_short', 'code', 'llm_long'] * 2, peer)
                verification.verify_audit_snapshot()
        final = verification.snapshot()
        verification.results['final_snapshot'] = final
        assert not any(final[k] for k in ('queued', 'claimed', 'running', 'auditPending')), final
        verification.results['passed'] = True
    finally:
        verification.client.close()
        verification.save()


if __name__ == '__main__':
    main()
