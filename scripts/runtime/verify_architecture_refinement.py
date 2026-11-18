"""在一次性 PostgreSQL 和真实 Dify 上验证协议版本、统一运行入口与远程操作审计。"""
import json
import os
from argparse import Namespace
from copy import deepcopy
from pathlib import Path
from uuid import uuid4

import httpx

from verify_run_chain import Verification, graph, user_headers

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / os.environ.get('AGENT_VERIFICATION_CACHE', '.cache/architecture-refinement')
OFFSET = int(os.environ.get('AGENT_VERIFICATION_PORT_OFFSET', '20000'))


def json_sql(value):
    # 只向显式指定的一次性数据库写入本脚本生成的夹具。
    return "'" + json.dumps(value, ensure_ascii=False).replace("'", "''") + "'::jsonb"


class ArchitectureVerification(Verification):
    def __init__(self):
        state = json.loads((CACHE / 'state.json').read_text(encoding='utf-8'))
        os.environ['JWT_SECRET'] = state['jwt_secret']
        super().__init__(Namespace(postgres=state['postgres'], lab=f'http://127.0.0.1:{18084 + OFFSET}',
                                   output=str(CACHE / 'architecture-results.json')))
        self.gateway = httpx.Client(base_url=f'http://127.0.0.1:{18080 + OFFSET}', timeout=45, trust_env=False)
        registered = self.gateway.post('/agent/api/users/register', json={
            'username': 'architecture-' + uuid4().hex[:12], 'password': uuid4().hex}).json()
        assert registered['code'] == 200, registered
        self.user = registered['data']['id']
        self.headers = user_headers(self.user)
        self.browser = {'user': registered['data'], 'token': self.headers['Authorization'][7:]}

    def call(self, method, suffix, *, mode='standard', error=None, **kwargs):
        response = self.client.request(method, '/api/lab/' + mode + suffix, headers=self.headers, **kwargs)
        response.raise_for_status()
        data = response.json()
        if error:
            assert data.get('error', {}).get('code') == error, data
        else:
            assert data['code'] == 200, data
        return data.get('data')

    def create_task(self, name, source, protocol=None, app_mode='workflow'):
        task_id = str(uuid4())
        self.sql(f"INSERT INTO task_repository(id,name,dify_app_mode,template_graph,standard_step_protocol,publish_status) "
                 f"VALUES ('{task_id}','{name}','{app_mode}',{json_sql({'graph': source})},{json_sql(protocol or {})},'DRAFT')")
        self.publish_task(task_id)
        return task_id

    def stream(self, task, source, *, suffix='/execute/stream', mode='standard', **fields):
        body = {'taskId': task, 'userId': self.user, 'requestId': str(uuid4()), 'graph': source, **fields}
        with self.client.stream('POST', f'/api/lab/{mode}{suffix}', headers=self.headers, json=body) as response:
            response.raise_for_status()
            return [json.loads(line[5:]) for line in response.iter_lines() if line.startswith('data:')]

    def protocol(self):
        source = graph()
        for index, node in enumerate(source['nodes']):
            node['position'] = {'x': 100 + index * 350, 'y': 150}
            node['type'] = 'custom'
        protocol = {'version': 'v1', 'steps': [{'stepId': 'required', 'title': '原教学步骤',
                     'validators': [{'type': 'NODE_EXISTS', 'nodeId': 'start'}]}]}
        task = self.create_task('协议更新回归', source, protocol)
        params = {'userId': self.user, 'taskId': task}
        action = {**params, 'graphData': source}
        original = self.call('GET', '/view', params=params)
        self.call('POST', '/step/complete', json=action)
        events = self.stream(task, source, inputs={'text': 'before-change'})
        assert events[-1]['data']['status'] == 'succeeded', events
        old_run = events[0]['data']['runId']
        self.call('POST', '/submit', params={'taskId': task}, json=source)
        old_state = self.rows(f"SELECT graph_data,protocol_version,status FROM student_workflow WHERE user_id='{self.user}' AND task_id='{task}'")
        protocol['steps'][0]['title'] = '修改后的教学步骤'
        self.sql(f"UPDATE task_repository SET standard_step_protocol={json_sql(protocol)} WHERE id='{task}'")
        self.publish_task(task)
        current = self.call('GET', '/view', params=params)
        assert current['state']['protocolVersion'] == original['protocol']['version']
        assert current['protocol']['version'] != current['state']['protocolVersion']
        for endpoint in ['/workflow', '/step/validate', '/step/complete']:
            self.call('POST', endpoint, json={**action, 'graphData': {'nodes': [], 'edges': []}}, error='task_version_changed' if endpoint == '/workflow' else 'protocol_changed')
        self.call('POST', '/submit', params={'taskId': task}, json=source, error='task_version_changed')
        rejected = self.stream(task, source, inputs={'text': 'must-not-run'})
        assert [event['event'] for event in rejected] == ['error'] and rejected[0]['code'] == 'task_version_changed', rejected
        assert self.rows(f"SELECT graph_data,protocol_version,status FROM student_workflow WHERE user_id='{self.user}' AND task_id='{task}'") == old_state
        assert self.sql(f"SELECT count(*) FROM lab_workflow_run WHERE task_id='{task}'") == '1'
        batch = self.call('POST', '/view/batch', json={'userId': self.user, 'taskIds': [task]})
        assert batch[task]['protocolOutdated'] is True, batch
        self.call('POST', '/reset', params=params)
        reset = self.call('GET', '/view', params=params)
        assert reset['state']['protocolVersion'] == current['protocol']['version']
        assert reset['state']['completedSteps'] == [] and reset['state']['currentStepIndex'] == 0
        incomplete = self.stream(task, source, inputs={'text': 'not-completed'})
        assert incomplete[-1]['code'] == 'steps_not_completed', incomplete
        self.call('POST', '/step/complete', json=action)
        executed = self.call('POST', '/execute', json={**params, 'requestId': str(uuid4()),
                             'graph': source, 'inputs': {'text': 'after-reset'}})
        self.call('POST', '/submit', params={'taskId': task}, json=source)
        self.wait(f"SELECT id FROM execution_trace WHERE id='{old_run}'", lambda rows: len(rows) == 1)
        self.record('protocol_update_rejects_writes_and_runs_until_reset', rejected_operations=5,
                    submitted_status_cannot_bypass=True, old_graph_preserved=True, old_trace_preserved=True,
                    blocking_run_after_reset=executed['runId'])
        # 为浏览器留一个已完成但协议过期的进度，检查提示、按钮和重置流程。
        protocol['steps'][0]['title'] = '浏览器需要确认的新教学步骤'
        self.sql(f"UPDATE task_repository SET standard_step_protocol={json_sql(protocol)} WHERE id='{task}'")
        self.publish_task(task)
        self.browser['standardTask'] = task
        self.browser['workflowGraph'] = source

    def chat(self):
        source = deepcopy(self.browser['workflowGraph'])
        source['nodes'][0]['data']['variables'] = []
        source['nodes'].insert(1, {'id': 'counter', 'type': 'custom', 'position': {'x': 450, 'y': 150}, 'data': {
            'type': 'assigner', 'title': '计数', 'version': '2', 'items': [{'variable_selector': ['conversation', 'turns'],
            'input_type': 'constant', 'operation': '+=', 'value': 1}]}})
        source['nodes'][-1]['position']['x'] = 800
        source['nodes'][-1]['data'] = {'type': 'answer', 'title': '回复',
            'answer': '{{#sys.query#}}:{{#conversation.turns#}}:{{#env.label#}}'}
        source['edges'] = [dict(source['edges'][0], id='start-counter', target='counter'),
                           dict(source['edges'][0], id='counter-end', source='counter')]
        source['conversation_variables'] = [{'id': str(uuid4()), 'name': 'turns', 'value_type': 'integer', 'value': 0}]
        source['environment_variables'] = [{'id': str(uuid4()), 'name': 'label', 'value_type': 'string', 'value': 'old'}]
        task = self.create_task('统一聊天入口回归', source, app_mode='advanced-chat')
        self.call('GET', '/view', params={'userId': self.user, 'taskId': task})
        variables = [dict(source['environment_variables'][0], value='override')]
        followup = {}
        for index, endpoint in enumerate(['/execute/stream', '/execute/chat/stream', '/execute'], 1):
            body = {'inputs': {'empty': ' ', 'zero': 0, 'enabled': False}, 'query': f'turn-{index}',
                    'environment_variables': variables, **followup}
            if endpoint == '/execute':
                result = self.call('POST', endpoint, json={'userId': self.user, 'taskId': task,
                    'requestId': str(uuid4()), 'graph': source, **body})
                run = self.rows(f"SELECT terminal_event FROM lab_workflow_run WHERE id='{result['runId']}'")[0]
                terminal = run['terminal_event']
            else:
                events = self.stream(task, source, suffix=endpoint, **body)
                # 聊天流可能在 workflow_finished 之后发送 message_end，按事件类型取终态。
                terminal = next((event for event in events if event['event'] == 'workflow_finished'), events[-1])
                reply = next(event for event in events if event['event'] == 'message_end')
                followup = {'conversation_id': reply['conversation_id'], 'parent_message_id': reply['message_id']}
            assert terminal.get('data', {}).get('outputs', {}).get('answer') == f'turn-{index}:{index}:override', terminal
        self.record('three_entrypoints_resume_real_dify_conversation', turns=3, environment_override_preserved=True)
        self.browser['chatTask'] = task

    def audit(self):
        teacher = str(uuid4())
        token = user_headers(teacher, 'teacher')['Authorization']
        # 直连业务服务，仅使用有效 Bearer；操作者应由认证上下文取得。
        response = httpx.post(f'http://127.0.0.1:{18081 + OFFSET}/api/task/manage/from-graph',
                    headers={'Authorization': token}, json={'name': '操作审计回归', 'mode': 'workflow', 'graph': graph()},
                    timeout=20, trust_env=False)
        assert response.json()['code'] == 200, response.text
        self.wait(f"SELECT operator_id FROM audit_log WHERE action='task_from_graph' AND operator_id='{teacher}'",
                  lambda rows: len(rows) == 1)
        response = self.gateway.post('/agent/api/task/create', headers=self.headers, json={})
        assert response.status_code == 405, response.text
        self.record('shared_audit_adapter_and_retired_task_route', bearer_only_operator_recorded=True, retired_route_http=405)


if __name__ == '__main__':
    verification = ArchitectureVerification()
    try:
        verification.protocol()
        verification.chat()
        verification.audit()
        verification.results['passed'] = True
        # 此文件含仅用于隔离环境的短期令牌，验证后删除，不能作为验收附件发布。
        (CACHE / 'browser-session.json').write_text(json.dumps(verification.browser, ensure_ascii=False), encoding='utf-8')
    except Exception as error:
        verification.results['passed'] = False
        verification.results['failure'] = str(error)
        raise
    finally:
        verification.save()
