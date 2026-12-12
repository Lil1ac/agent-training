"""通过隔离网关验证任务配置生成、预览、发布、标准演练及真实 Dify 提交。"""

import json
import os
import re
import time
from copy import deepcopy
from pathlib import Path
from runpy import run_path
from uuid import UUID, uuid4

import httpx

ROOT = Path(__file__).resolve().parents[2]
FIXTURES = ROOT / 'scripts/runtime/fixtures/training-task'
GENERATOR = ROOT / '.agents/skills/training-task-builder/scripts/build_task.py'
GRADING_CASE = {
    'name': '设备迁移演练',
    'topic': '边缘设备迁移协调会',
    'decisions': '- 8 月 19 日切换北区测试设备\n- 每批保留 2 台运行旧版本',
    'actions': '- 阿岑周二分发回滚清单\n- 小靳周五归档设备映射表',
}
GRADING_RULES = {'MINUTES', 'TOPIC', 'DECISIONS', 'ACTIONS'}
FIXED_TEMPLATE_FAILURES = {
    'TOPIC': '会议主题未保留',
    'DECISIONS': '有会议决定未保留',
    'ACTIONS': '有待办未保留，请检查模板是否使用 actions',
}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def compile_fixture():
    # 复用教师导入生成器，直接返回内存对象，独立运行之间不共享文件。
    compiler = run_path(str(GENERATOR))
    dsl = compiler['read_object'](FIXTURES / 'meeting-notes.yml')
    recipe = read_json(FIXTURES / 'meeting-notes.recipe.json')
    return compiler['compile_task'](dsl, recipe)


def assert_submission_details(call, teacher, student, params, run_id, graph, test_case):
    summaries = call('GET', '/lab/submissions', teacher, params=params)
    require([row['submittedRunId'] for row in summaries] == [run_id], '教师列表未准确关联原交卷')
    detail = call('GET', f'/lab/submissions/{run_id}', teacher)
    require(detail['submittedRunId'] == run_id and detail['mode'] == 'standard', '教师详情交卷编号或模式错误')
    require(detail['taskId'] == params['taskId'] and detail['userId'] == params['userId'], '教师详情未关联原任务和学生')
    require(detail['status'] == 'SUCCEEDED' and detail['graphData'] == graph, '教师详情未保留成功的交卷图')
    trace = detail['trace']
    require(trace and trace['id'] == run_id, '教师详情缺少原运行轨迹')
    require(all(trace['inputs'][key] == value for key, value in test_case['question'].items()),
            '原运行未保留学生的示例输入')
    require(trace['outputs']['minutes'].strip() == test_case['hint'].strip(), '示例运行的纪要输出不符')
    parsed_logs = trace['parsedLogs']
    if isinstance(parsed_logs, str):
        parsed_logs = json.loads(parsed_logs)
    require({'start', 'format', 'end'} <= {step.get('node_id') for step in parsed_logs['steps']},
            '原执行轨迹缺少会议纪要节点事件')
    call('GET', f'/lab/submissions/{run_id}', student, status=403)
    return detail


def assert_hidden_case_private(payload):
    fragments = (line.removeprefix('- ') for value in GRADING_CASE.values() for line in value.splitlines())
    rendered = json.dumps(payload, ensure_ascii=False)
    require(all(fragment not in rendered for fragment in fragments), '学生可见数据泄露正式用例内容')


def assert_grading_rules(checks, expected):
    require(len(checks) == len(expected) and {check['code']: check['status'] for check in checks} == expected,
            '会议纪要规则结果与预期不符')


def wait_for_grading(call, teacher, student, task_id, run_id, timeout, *, fixed_template_output=None):
    uses_variables = fixed_template_output is None
    expected_status = 'PASSED' if uses_variables else 'FAILED'
    expected_passed_cases = int(uses_variables)
    expected_rules = dict.fromkeys(GRADING_RULES, 'PASSED')
    if not uses_variables:
        expected_rules.update(dict.fromkeys(FIXED_TEMPLATE_FAILURES, 'FAILED'))

    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = call('GET', '/lab/standard/evaluation', student, params={'taskId': task_id})
        require(result.get('submittedRunId') == run_id, '学生评分结果未关联原交卷')
        require(set(result) <= {'status', 'submittedRunId', 'checks', 'passedCases', 'totalCases', 'kind'},
                '学生评分接口返回了摘要以外的字段')
        require(all(set(check) <= {'code', 'status', 'message', 'label'} for check in result['checks']),
                '学生评分检查包含逐用例详情字段')
        assert_hidden_case_private(result)
        if result['status'] not in {'PENDING', 'RUNNING'}:
            break
        time.sleep(.25)
    else:
        raise AssertionError('等待会议纪要正式评分完成超时')

    require(result['status'] == expected_status, f"会议纪要正式评分状态为 {result['status']}，预期 {expected_status}")
    require(result['passedCases'] == expected_passed_cases and result['totalCases'] == 1,
            '学生评分摘要的用例数不符')
    assert_grading_rules(result['checks'], expected_rules)
    url = f'/lab/submissions/{run_id}/evaluation'
    call('GET', url, student, status=403)
    detail = call('GET', url, teacher)
    require(detail['status'] == expected_status and detail['submittedRunId'] == run_id
            and detail['passedCases'] == expected_passed_cases and detail['totalCases'] == 1,
            '教师评分详情与学生摘要不符')
    assert_grading_rules(detail['checks'], expected_rules)
    require(len(detail['cases']) == 1, '教师评分缺少正式用例详情')
    case = detail['cases'][0]
    expected_inputs = {key: value for key, value in GRADING_CASE.items() if key != 'name'}
    require(case['name'] == GRADING_CASE['name'] and case['inputs'] == expected_inputs
            and case['status'] == expected_status, '教师评分详情与隐藏输入或评分结果不符')
    assert_grading_rules(case['checks'], expected_rules)
    output = case.get('output')
    if uses_variables:
        require(isinstance(output, str) and all(value in output for value in expected_inputs.values()),
                '正式用例运行输出未保留隐藏输入')
    else:
        # 只有隐藏输入下真实渲染出了固定正文，且失败项来自内容规则，才成立。
        require(isinstance(output, str) and output.strip() == fixed_template_output.strip() and output.strip(),
                '固定模板的正式用例应仍输出公开样例正文')
        reasons = {check['code']: check.get('message') for check in case['checks']}
        require(not detail.get('reason') and not case.get('reason')
                and all(reasons.get(code) == message for code, message in FIXED_TEMPLATE_FAILURES.items()),
                '固定模板未得到主题、决定和待办的逐项内容错误')
    return detail


def register_student(call):
    credentials = {'username': 'meeting-' + uuid4().hex[:10], 'password': uuid4().hex}
    registered = call('POST', '/users/register', json=credentials)
    require(registered['role'] == 'student' and registered['username'] == credentials['username']
            and not registered.get('password'), '公开注册未创建脱敏的学生身份')
    student_id = str(UUID(registered['id']))
    login = call('POST', '/users/login', json=credentials)
    require(login['userId'] == student_id and login['role'] == 'student' and login.get('token'),
            '学生登录未返回对应的访问令牌')
    return student_id, {'Authorization': f"Bearer {login['token']}"}


def submit_sample(call, student, params, config, poll_timeout, *, check_grading, fixed_template=None):
    view = call('GET', '/lab/standard/view', student, params=params)
    require(view['taskGraphData'] == config['templateGraph'], '标准演练未使用发布的学生模板图')
    if check_grading:
        assert_hidden_case_private(view)
        before_submit = call('GET', '/lab/standard/evaluation', student, params={'taskId': params['taskId']})
        require(before_submit == {'status': 'NOT_SUBMITTED', 'checks': []}, '提交前评分摘要状态或字段不符')
    graph = deepcopy(view['taskGraphData']['graph'])
    reference = config['answerGraph']['graph']
    nodes = {node['id']: node for node in reference['nodes']}
    edges = {(edge['source'], edge['target']): edge for edge in reference['edges']}
    complete = '/lab/standard/step/complete'
    call('POST', complete, student, error='step_validation_failed', json={**params, 'graphData': graph})

    # 每个学生逐步加空节点、连线和填写字段，固定模板也要经过对应步骤的实际校验。
    for index, step in enumerate(config['standardStepProtocol']['steps'], start=1):
        for rule in step['validators']:
            match rule['type']:
                case 'NODE_EXISTS':
                    source = nodes[rule['nodeId']]
                    empty_node = {**source, 'data': {'title': source['data']['title'], 'type': source['data']['type']}}
                    graph['nodes'].append(empty_node)
                case 'EDGE_EXISTS':
                    graph['edges'].append(edges[rule['sourceNodeId'], rule['targetNodeId']])
                case 'FIELD_EQUALS':
                    node = next(n for n in graph['nodes'] if n['id'] == rule['nodeId'])
                    field = rule['fieldPath'].removeprefix('data.')
                    value = nodes[node['id']]['data'][field]
                    if fixed_template is not None and node['id'] == 'format' and field == 'template':
                        # 这一步允许学生自行排版，合法的固定 Markdown 正文也能通过结构检查。
                        value = fixed_template
                    node['data'][field] = value
                case _:
                    raise AssertionError(f"会议纪要示例出现未知步骤校验器 {rule['type']}")
        state = call('POST', complete, student, json={**params, 'graphData': graph})
        require(state['currentStepIndex'] == index, f'标准演练未推进到第 {index} 步')

    sample_input = config['testCases'][0]['question']
    run = call('POST', '/lab/standard/execute', student, json={
        **params, 'requestId': str(uuid4()), 'inputs': sample_input, 'graph': graph,
    })
    call('POST', '/lab/standard/submit', student, params={'taskId': params['taskId']}, json=graph)
    progress = call('GET', '/lab/standard/workflow', student, params=params)
    submitted_run = run['runId']
    require(progress['status'] == 'SUBMITTED' and progress['submittedRunId'] == submitted_run,
            '演练交卷未关联刚完成的运行')

    deadline = time.monotonic() + poll_timeout
    while time.monotonic() < deadline:
        traces = call('GET', '/execution-trace/list', student, params={**params, 'size': 10})
        if any(row['id'] == submitted_run for row in traces['items']):
            return submitted_run, graph
        time.sleep(.2)
    raise AssertionError('会议纪要运行的执行轨迹未投递')


def grading_evidence(detail):
    return {
        'status': detail['status'],
        'total_cases': detail['totalCases'],
        'passed_cases': detail['passedCases'],
        'passed_rules': sorted(check['code'] for check in detail['checks'] if check['status'] == 'PASSED'),
        'student_summary_verified': True,
        'teacher_details_verified': True,
    }


def verify(client, *, teacher_headers, check_grading=True, poll_timeout=60):
    """使用调用方已启动的隔离网关验收练习发布、提交流程，仅返回可公开的聚合结果。"""
    result, _ = _verify(client, teacher_headers, compile_fixture(), check_grading, poll_timeout)
    return result


def _verify(client, teacher, config, check_grading, poll_timeout):
    require(poll_timeout > 0, '实训验收轮询超时必须大于零')

    def call(method, path, headers=None, status=200, error=None, raw=False, **kwargs):
        response = client.request(method, path, headers=headers, **kwargs)
        require(response.status_code == status, f'{method} {path} HTTP {response.status_code}，预期 {status}')
        if status != 200:
            return None
        body = response.json()
        if raw:
            return body
        if error:
            require((body.get('error') or {}).get('code') == error, f'{method} {path} 未返回预期业务错误 {error}')
        else:
            require(body.get('code') == 200, f'{method} {path} 未返回成功业务响应')
        return body.get('data')

    student_id, student = register_student(call)
    base = '/task/manage/config'
    require(call('GET', base + '/examples/meeting-notes', teacher) == config, '教师内置示例与生成配置不同')
    call('POST', base, student, status=403, json=config)

    # 预览和校验失败都不能在任务列表留下记录。
    config['name'] += ' ' + uuid4().hex[:8]
    preview = call('POST', base + '/preview', teacher, json=config)
    require(preview['draft']['name'] == config['name'], '任务预览未返回预期草稿')
    invalid = deepcopy(config)
    invalid['standardStepProtocol']['steps'][0]['validators'][0]['nodeId'] = 'not-a-node'
    call('POST', base, teacher, error='bad_task_config', json=invalid)
    found = call('GET', '/task/manage/list-page', teacher, params={'keyword': config['name']})
    require(found['total'] == 0, '预览或无效任务配置意外留下草稿')

    created = call('POST', base, teacher, json=preview['draft'])
    task_id = created['id']
    require(created['publishStatus'] == 'DRAFT' and not created.get('publishedVersionId'), '配置导入必须创建草稿')
    require(created['templateGraph'] == config['templateGraph'] and created['difyGraph'] == config['answerGraph'],
            '草稿模板图或教师参考图与任务配置不一致')
    require(created['testCases'] == config['testCases'] and created['standardStepProtocol'] == config['standardStepProtocol'],
            '草稿建议用例或标准演练步骤与任务配置不一致')
    call('GET', '/task/' + task_id, student, status=403)

    # 通过现有教师编辑和发布入口保存微调，不从导入接口写发布状态。
    changed = config['description'] + '\n\n请检查纪要中的待办负责人。'
    call('PUT', '/task/manage/' + task_id, teacher, json={'description': changed})
    if check_grading:
        grading_path = f'/task/manage/{task_id}/grading'
        grading_config = {'enabled': True, 'cases': [GRADING_CASE]}
        # 正式评分题库只从教师端配置，公开建议测试继续使用原样例。
        saved = call('PUT', grading_path, teacher, raw=True, json=grading_config)
        require(saved == grading_config, '教师未能保存隐藏评分用例')
        call('GET', grading_path, student, status=403)
    published = call('POST', '/task/manage/' + task_id + '/publish', teacher)
    require(published['publishedVersionId'] and published['description'] == changed, '教师微调未随任务版本发布')
    for public_task in (call('GET', '/task/' + task_id, student),
                        call('POST', '/task/batch', student, json=[task_id])[0]):
        require(public_task['description'] == changed and not public_task.get('difyGraph'),
                '学生任务未展示当前版本或暴露教师参考图')
        if check_grading:
            require(not public_task.get('meetingNotesGrading'), '学生任务包含完整的会议纪要评分配置')
            assert_hidden_case_private(public_task)

    test_case = config['testCases'][0]
    if check_grading:
        require(all(value != GRADING_CASE[key] for key, value in test_case['question'].items()),
                '正式用例输入与公开样例重复')
    params = {'userId': student_id, 'taskId': task_id}
    submitted_run, graph = submit_sample(call, student, params, config, poll_timeout, check_grading=check_grading)

    grading_detail = None
    if check_grading:
        # 评分后台会再次调用引擎，先等它完成再发起独立的学生试跑。
        grading_detail = wait_for_grading(call, teacher, student, task_id, submitted_run, poll_timeout)
    original = assert_submission_details(call, teacher, student, params, submitted_run, graph, test_case)

    rerun_graph = deepcopy(graph)
    next(node for node in rerun_graph['nodes'] if node['id'] == 'format')['data']['title'] = '试跑排版'
    rerun_inputs = {**test_case['question'], 'topic': '重试会议'}
    rerun = call('POST', '/lab/standard/execute', student, json={
        **params, 'requestId': str(uuid4()), 'inputs': rerun_inputs, 'graph': rerun_graph,
    })
    require(rerun['runId'] != submitted_run, '学生试跑与原交卷复用了同一个运行单')
    missing = client.get(f"/lab/submissions/{rerun['runId']}", headers=teacher)
    require(missing.status_code == 404 or (missing.json().get('error') or {}).get('code') == 'submission_not_found',
            '未交卷的学生试跑出现在教师交卷详情')
    require(original == assert_submission_details(call, teacher, student, params, submitted_run, graph, test_case),
            '学生试跑覆盖了原交卷详情')

    call('POST', '/lab/standard/reset', student, params=params)
    reset = call('GET', '/lab/standard/workflow', student, params=params)
    require(reset['currentStepIndex'] == 0 and not reset.get('submittedRunId'), '学生重置未清除当前演练进度')
    require(original == assert_submission_details(call, teacher, student, params, submitted_run, graph, test_case),
            '学生重置改变了教师保留的交卷详情')
    result = {
        'step_count': len(config['standardStepProtocol']['steps']),
        'submission_status': 'SUBMITTED',
        'sample_output_verified': True,
        'detail_preserved_after_reset': True,
    }
    if check_grading:
        after_reset = call('GET', '/lab/standard/evaluation', student, params={'taskId': task_id})
        require(after_reset == {'status': 'NOT_SUBMITTED', 'checks': []}, '学生重置后仍看到旧交卷的摘要')
        require(call('GET', f'/lab/submissions/{submitted_run}/evaluation', teacher) == grading_detail,
                '学生重置后教师无法复核原评分')
        fixed_student_id, fixed_student = register_student(call)
        require(fixed_student_id != student_id, '两份对照答卷必须来自独立学生')
        fixed_params = {'userId': fixed_student_id, 'taskId': task_id}
        fixed_output = test_case['hint']
        fixed_run, fixed_graph = submit_sample(call, fixed_student, fixed_params, config, poll_timeout,
                                               check_grading=True, fixed_template=fixed_output)
        require(fixed_run != submitted_run, '两份对照答卷必须来自独立运行单')
        fixed_submission = assert_submission_details(call, teacher, fixed_student, fixed_params,
                                                     fixed_run, fixed_graph, test_case)
        require(fixed_submission['taskVersionId'] == original['taskVersionId'] == published['publishedVersionId'],
                '两份对照答卷未使用同一个发布版本')
        fixed_grading = wait_for_grading(call, teacher, fixed_student, task_id, fixed_run, poll_timeout,
                                         fixed_template_output=fixed_output)

        passed_grading = grading_evidence(grading_detail)
        result['grading'] = passed_grading
        sample = {field: result[field] for field in ('step_count', 'submission_status', 'sample_output_verified')}
        result['grading_comparison'] = {
            'variable_template': {**sample, **passed_grading, 'failed_rules': []},
            'fixed_sample_template': {
                **sample, **grading_evidence(fixed_grading), 'failed_rules': sorted(FIXED_TEMPLATE_FAILURES),
            },
        }
    return result, {'task_id': task_id, 'run_id': submitted_run, 'rerun_id': rerun['runId']}


def main():
    # 旧命令继续使用原隔离环境的状态文件、生成物与输出字段，发布包调用不读取这些配置。
    from verify_run_chain import user_headers

    cache = ROOT / os.environ.get('AGENT_VERIFICATION_CACHE', '.cache/training-task-builder')
    offset = int(os.environ.get('AGENT_VERIFICATION_PORT_OFFSET', '31000'))
    state = read_json(cache / 'state.json')
    require(re.fullmatch(r'agent-run-verification-[0-9a-f]{8}', state['postgres']), '需要独立验证数据库')
    os.environ['JWT_SECRET'] = state['jwt_secret']
    config = compile_fixture()
    (cache / 'generated-meeting-notes.json').write_text(json.dumps(config, ensure_ascii=False, indent=2) + '\n',
                                                       encoding='utf-8', newline='\n')
    teacher = user_headers(str(uuid4()), 'teacher')
    with httpx.Client(base_url=f'http://127.0.0.1:{18080 + offset}/agent/api', timeout=45, trust_env=False) as client:
        result, identifiers = _verify(client, teacher, config, check_grading=False, poll_timeout=15)
    print(json.dumps({
        **identifiers,
        'step_count': result['step_count'],
        'status': result['submission_status'],
        'detail_preserved_after_reset': result['detail_preserved_after_reset'],
    }))


if __name__ == '__main__':
    main()
