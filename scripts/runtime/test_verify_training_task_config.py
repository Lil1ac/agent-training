"""发布验收对会议纪要正式评分的证据和隐私断言。"""

import unittest
from unittest.mock import Mock, call, patch

from verify_training_task_config import (
    FIXED_TEMPLATE_FAILURES,
    GRADING_CASE,
    GRADING_RULES,
    ROOT,
    compile_fixture,
    grading_evidence,
    read_json,
    wait_for_grading,
)


class MeetingNotesReleaseVerificationTest(unittest.TestCase):
    def test_fixture_matches_product_example_and_keeps_hidden_input_separate(self):
        packaged = ROOT / ('agent-training-backend/agent-training-service/service-task'
                           '/src/main/resources/task-config-examples/meeting-notes.json')
        fixture = compile_fixture()
        self.assertEqual(fixture, read_json(packaged))
        self.assertEqual(len(fixture['standardStepProtocol']['steps']), 6)
        for key, value in fixture['testCases'][0]['question'].items():
            self.assertNotEqual(value, GRADING_CASE[key])

    def setUp(self):
        self.student = {'Authorization': 'Bearer student-fixture'}
        self.teacher = {'Authorization': 'Bearer teacher-fixture'}
        self.summary = {
            'status': 'PASSED', 'submittedRunId': 'submission', 'totalCases': 1, 'passedCases': 1,
            'checks': [{'code': code, 'status': 'PASSED'} for code in sorted(GRADING_RULES)],
        }
        inputs = {key: value for key, value in GRADING_CASE.items() if key != 'name'}
        self.detail = {
            **self.summary,
            'cases': [{
                'name': GRADING_CASE['name'], 'status': 'PASSED', 'inputs': inputs,
                'output': '\n\n'.join(inputs.values()), 'checks': self.summary['checks'],
            }],
        }

    @patch('verify_training_task_config.time.sleep')
    def test_wait_checks_student_summary_and_teacher_only_hidden_case(self, sleep):
        pending = {'status': 'PENDING', 'submittedRunId': 'submission', 'checks': []}
        request = Mock(side_effect=[pending, self.summary, None, self.detail])

        self.assertEqual(wait_for_grading(request, self.teacher, self.student, 'task', 'submission', 1), self.detail)
        sleep.assert_called_once()
        student_call = call('GET', '/lab/standard/evaluation', self.student, params={'taskId': 'task'})
        self.assertEqual(request.call_args_list, [
            student_call, student_call,
            call('GET', '/lab/submissions/submission/evaluation', self.student, status=403),
            call('GET', '/lab/submissions/submission/evaluation', self.teacher),
        ])

    def test_student_summary_must_never_contain_a_hidden_case_fragment(self):
        leaked_fragment = GRADING_CASE['decisions'].splitlines()[0].removeprefix('- ')
        self.summary['checks'][0]['message'] = f'判题详情：{leaked_fragment}'
        request = Mock(return_value=self.summary)
        with self.assertRaisesRegex(AssertionError, '正式用例内容'):
            wait_for_grading(request, self.teacher, self.student, 'task', 'submission', 1)
        request.assert_called_once()

    def test_passed_case_still_requires_engine_output_for_all_hidden_inputs(self):
        self.detail['cases'][0]['output'] = GRADING_CASE['topic']
        request = Mock(side_effect=[self.summary, None, self.detail])
        with self.assertRaisesRegex(AssertionError, '运行输出未保留隐藏输入'):
            wait_for_grading(request, self.teacher, self.student, 'task', 'submission', 1)

    def fixed_template_grading(self):
        sample = compile_fixture()['testCases'][0]['hint']
        checks = [
            {'code': 'MINUTES', 'status': 'PASSED', 'message': '纪要已输出'},
            *({'code': code, 'status': 'FAILED', 'message': message}
              for code, message in FIXED_TEMPLATE_FAILURES.items()),
        ]
        summary = {**self.summary, 'status': 'FAILED', 'passedCases': 0, 'checks': checks}
        detail = {**summary, 'cases': [{**self.detail['cases'][0], 'status': 'FAILED',
                                        'output': sample, 'checks': checks}]}
        return sample, summary, detail

    def test_fixed_sample_can_fail_hidden_content_while_engine_outputs_minutes(self):
        sample, summary, detail = self.fixed_template_grading()
        request = Mock(side_effect=[summary, None, detail])
        checked = wait_for_grading(request, self.teacher, self.student, 'task', 'submission', 1,
                                   fixed_template_output=sample)

        self.assertEqual(checked, detail)
        evidence = grading_evidence(checked)
        self.assertEqual(evidence['status'], 'FAILED')
        self.assertEqual(evidence['passed_cases'], 0)
        self.assertEqual(evidence['passed_rules'], ['MINUTES'])

    def test_unconfirmed_execution_cannot_pass_fixed_template_comparison(self):
        sample = compile_fixture()['testCases'][0]['hint']
        request = Mock(return_value={**self.summary, 'status': 'REVIEW_REQUIRED', 'checks': []})
        with self.assertRaisesRegex(AssertionError, 'REVIEW_REQUIRED.*FAILED'):
            wait_for_grading(request, self.teacher, self.student, 'task', 'submission', 1,
                             fixed_template_output=sample)

    def test_fixed_template_failure_needs_expected_engine_output_and_teacher_reasons(self):
        for field, value, problem in (
            ('output', None, '仍输出公开样例正文'),
            ('reason', 'engines offline', '逐项内容错误'),
        ):
            with self.subTest(field=field):
                sample, summary, detail = self.fixed_template_grading()
                detail['cases'][0][field] = value
                request = Mock(side_effect=[summary, None, detail])
                with self.assertRaisesRegex(AssertionError, problem):
                    wait_for_grading(request, self.teacher, self.student, 'task', 'submission', 1,
                                     fixed_template_output=sample)


if __name__ == '__main__':
    unittest.main()
