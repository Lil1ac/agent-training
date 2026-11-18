"""队列验收的对账回归。使用合成 SSE 和数据库结果，无需启动服务。"""

import unittest

from verify_run_queue import stream_outcome, verify_batch_runs


class QueueEvidenceTest(unittest.TestCase):
    def setUp(self):
        self.request = {'requestId': 'request-success', 'inputs': {'text': 'hello'}}
        self.success = [
            {'event': 'run_receipt', 'data': {'runId': 'run-success'}},
            {'event': 'workflow_started'},
            {'event': 'workflow_finished', 'data': {'status': 'succeeded', 'outputs': {'result': 'hello'}}},
        ]
        self.rejection = [
            {'event': 'run_receipt', 'data': {'runId': 'run-busy'}},
            {'event': 'error', 'code': 'runtime_busy'},
        ]
        self.outcomes = [
            stream_outcome(self.request, {'events': self.success}),
            stream_outcome({'requestId': 'request-busy'}, {'events': self.rejection}),
        ]
        self.runs = [
            {**self.outcomes[0], 'audit_rows': 1, 'audit_status': 'SUCCEEDED', 'audit_delivered_at': 'timestamp'},
            {**self.outcomes[1], 'audit_rows': 0, 'audit_status': None, 'audit_delivered_at': None},
        ]

    def test_reconciles_individual_runs_in_any_query_order(self):
        verify_batch_runs(self.outcomes, self.runs[::-1])

    def test_detects_swapped_receipts_even_when_batch_totals_match(self):
        self.runs[0]['id'], self.runs[1]['id'] = self.runs[1]['id'], self.runs[0]['id']
        with self.assertRaises(AssertionError):
            verify_batch_runs(self.outcomes, self.runs)

    def test_detects_audit_attached_to_rejected_run(self):
        for key in ('audit_rows', 'audit_status', 'audit_delivered_at'):
            self.runs[0][key], self.runs[1][key] = self.runs[1][key], self.runs[0][key]
        with self.assertRaises(AssertionError):
            verify_batch_runs(self.outcomes, self.runs)

    def test_does_not_count_other_failures_as_capacity_rejections(self):
        for events in ([*self.success[:2], self.rejection[-1]],
                       [self.rejection[0], {'event': 'error', 'code': 'run_result_unknown'}],
                       []):
            with self.subTest(events=events), self.assertRaises(AssertionError):
                stream_outcome(self.request, {'events': events})


if __name__ == '__main__':
    unittest.main()
