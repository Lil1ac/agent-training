"""在隔离全栈环境验证发布、版本门禁和真实 Dify 审计；不连接日常平台数据库。"""
import json
import os
import time
from copy import deepcopy
from pathlib import Path
from uuid import uuid4

import httpx

from verify_run_chain import graph, user_headers

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / os.environ.get('AGENT_VERIFICATION_CACHE', '.cache/task-publication')
OFFSET = int(os.environ.get('AGENT_VERIFICATION_PORT_OFFSET', '30000'))


def main():
    state = json.loads((CACHE / 'state.json').read_text(encoding='utf-8'))
    assert state['postgres'].startswith(('agent-task-publication-', 'agent-run-verification-'))
    os.environ['JWT_SECRET'] = state['jwt_secret']
    gateway = f'http://127.0.0.1:{18080 + OFFSET}'
    client = httpx.Client(base_url=gateway + '/agent/api', timeout=45, trust_env=False)
    teacher_id = str(uuid4())
    teacher = user_headers(teacher_id, 'teacher')
    cases = []

    def call(method, path, *, headers=None, error=None, **kwargs):
        response = client.request(method, path, headers=headers or student, **kwargs)
        response.raise_for_status()
        result = response.json()
        if error:
            assert result.get('error', {}).get('code') == error, result
        else:
            assert result.get('code') == 200, result
        return result.get('data')

    registered = client.post('/users/register', json={'username': 'publication-' + uuid4().hex[:10],
                                                     'password': uuid4().hex}).json()
    assert registered['code'] == 200, registered
    student_id = registered['data']['id']
    student = user_headers(student_id)
    source = graph()
    task = call('POST', '/task/manage/from-graph', headers=teacher,
                json={'name': '发布快照回归 V1', 'mode': 'workflow', 'graph': source})
    task_id = task['id']
    forbidden = client.get('/task/' + task_id, headers=student)
    assert forbidden.status_code == 403
    forbidden = client.post('/task/manage/' + task_id + '/publish', headers=student)
    assert forbidden.status_code == 403
    protocol = {'version': 'v1', 'steps': [{'stepId': 'start-check', 'title': '检查开始节点',
                'validators': [{'type': 'NODE_EXISTS', 'nodeId': 'start'}]}]}
    call('PUT', '/task/manage/' + task_id, headers=teacher, json={'standardStepProtocol': protocol})
    first = call('POST', '/task/manage/' + task_id + '/publish', headers=teacher)
    version1 = first['publishedVersionId']
    cases.append('student_cannot_read_draft_or_publish')
    params = {'userId': student_id, 'taskId': task_id}

    def lab(method, suffix, mode='standard', **kwargs):
        return call(method, '/lab/' + mode + suffix, **kwargs)

    def complete():
        return lab('POST', '/step/complete', json={**params, 'graphData': source})

    def run(mode, text):
        result = lab('POST', '/execute', mode, json={**params, 'requestId': str(uuid4()),
                     'graph': source, 'inputs': {'text': text}})
        run_id = result['runId']
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline:
            traces = call('GET', '/execution-trace/list', params={**params, 'size': 100})
            if any(row['id'] == run_id for row in traces['items']):
                trace = call('GET', '/execution-trace/' + run_id)
                assert trace['status'] == 'SUCCEEDED' and trace['outputs'] == {'result': text}, trace
                return trace
            time.sleep(.2)
        raise AssertionError('Execution audit did not arrive')

    for mode in ['standard', 'experiment']:
        progress = lab('GET', '/workflow', mode, params=params)
        assert progress['taskVersionId'] == version1, progress
    complete()
    old_trace = run('standard', 'version-one')
    assert old_trace['taskVersionId'] == version1, old_trace
    lab('POST', '/submit', params={'taskId': task_id}, json=source)

    changed = deepcopy(source)
    changed['nodes'][0]['position'] = {'x': 123, 'y': 456}
    call('PUT', '/task/manage/' + task_id, headers=teacher,
         json={'name': '发布快照回归 V2', 'templateGraph': {'graph': changed},
               'publishStatus': 'DRAFT', 'publishedVersionId': str(uuid4())})
    for current in [call('GET', '/task/' + task_id), call('POST', '/task/batch', json=[task_id])[0]]:
        assert current['name'].endswith('V1') and current['publishedVersionId'] == version1, current
    listed = call('GET', '/task/list')
    assert next(row for row in listed if row['id'] == task_id)['name'].endswith('V1')
    cases.append('draft_edit_does_not_change_student_detail_batch_or_list')

    second = call('POST', '/task/manage/' + task_id + '/publish', headers=teacher)
    version2 = second['publishedVersionId']
    assert version2 != version1
    assert call('POST', '/task/manage/' + task_id + '/publish', headers=teacher)['publishedVersionId'] == version2
    for mode in ['standard', 'experiment']:
        lab('POST', '/workflow', mode, json={**params, 'graphData': source}, error='task_version_changed')
        lab('POST', '/execute', mode, json={**params, 'graph': source, 'inputs': {'text': 'rejected'}},
            error='task_version_changed')
        assert lab('GET', '/workflow', mode, params=params)['taskVersionId'] == version1
    lab('POST', '/step/complete', json={**params, 'graphData': source}, error='protocol_changed')
    lab('POST', '/submit', params={'taskId': task_id}, json=source, error='task_version_changed')
    cases.append('republish_without_step_changes_blocks_old_save_run_complete_and_submit')

    for mode in ['standard', 'experiment']:
        lab('POST', '/reset', mode, params=params)
        assert lab('GET', '/workflow', mode, params=params)['taskVersionId'] == version2
        if mode == 'standard': complete()
        new_trace = run(mode, 'version-two-' + mode)
        assert new_trace['taskVersionId'] == version2
    assert call('GET', '/execution-trace/' + old_trace['id'])['taskVersionId'] == version1
    cases.append('real_dify_runs_after_reset_and_historical_audit_keeps_original_version')

    internal = f'http://127.0.0.1:{18081 + OFFSET}/internal/tasks/{task_id}/versions/{version1}'
    assert httpx.get(internal, headers=teacher, trust_env=False).status_code == 401
    historical_response = httpx.get(internal, headers=user_headers('agent-service-execution', 'service', 'service'),
                                    trust_env=False)
    historical_response.raise_for_status()
    historical = historical_response.json()['data']
    # Feign 的解码器会解开统一响应，直接 HTTP 验证在这里显式读取 data。
    assert historical['publishedVersionId'] == version1 and historical['name'].endswith('V1'), historical
    call('POST', '/task/manage/' + task_id + '/unpublish', headers=teacher)
    assert client.get('/task/' + task_id, headers=student).status_code == 403
    assert call('GET', '/execution-trace/' + old_trace['id'])['taskVersionId'] == version1
    cases.append('history_requires_service_identity_and_survives_unpublish')
    call('POST', '/task/manage/' + task_id + '/publish', headers=teacher)

    # 仅供本轮浏览器操作；清理环境时删除，绝不写入验收报告。
    (CACHE / 'browser.private.json').write_text(json.dumps({'student': registered['data'],
        'studentToken': student['Authorization'][7:], 'teacherToken': teacher['Authorization'][7:],
        'teacher': {'id': teacher_id, 'username': '发布验证教师', 'role': 'teacher'}, 'taskId': task_id}), encoding='utf-8')
    report = {'passed': True, 'cases': cases, 'task_id': task_id, 'versions': [version1, version2],
              'real_dify_successful_runs': 3, 'historical_trace_id': old_trace['id']}
    (CACHE / 'http-results.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(report, ensure_ascii=True))


if __name__ == '__main__':
    main()
