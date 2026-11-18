"""验证调用尚未发出时的不确定 Redis 回执、取消和等待时限。"""
import unittest
from unittest.mock import Mock, patch

from redis.exceptions import TimeoutError as RedisTimeout
from model_quota import QuotaPolicy, RunModelQuota


class ModelQuotaWaitTest(unittest.TestCase):
    def setUp(self):
        self.policy = QuotaPolicy(provider="fixture", model="m", window_ms=4000, max_requests=2,
                                  max_tokens=200, estimated_tokens=100, timeout_seconds=5)
        self.reserve = Mock()
        self.control = Mock()
        self.control.exists.return_value = False
        with patch("model_quota.quota_script", return_value=self.reserve):
            self.gate = RunModelQuota("run", self.policy, self.control)

    def acquire(self):
        self.gate.acquire("langgenius/fixture", "fixture", "m")

    def test_uncertain_reservation_reuses_id_but_another_call_does_not(self):
        self.reserve.side_effect = [RedisTimeout(), 0, 0]
        self.acquire()
        self.acquire()
        ids = [invocation.kwargs["args"][-1] for invocation in self.reserve.call_args_list]
        self.assertEqual(ids[0], ids[1])
        self.assertNotEqual(ids[1], ids[2])

    def test_deadline_and_cross_process_cancellation(self):
        self.gate.deadline = 0
        with self.assertRaisesRegex(ValueError, "运行时限"):
            self.acquire()
        self.gate.deadline = float("inf")
        self.control.exists.side_effect = [False, True]
        self.reserve.return_value = 4000
        with self.assertRaisesRegex(ValueError, "停止"):
            self.acquire()
        self.reserve.assert_called_once()

    def test_other_model_and_closed_run(self):
        self.gate.acquire("other/fixture", "fixture", "m")
        self.gate.acquire("langgenius/fixture", "fixture", "other")
        self.reserve.assert_not_called()
        self.gate.closed.set()
        with self.assertRaisesRegex(ValueError, "停止"):
            self.acquire()

    def test_a_late_plugin_call_cannot_continue_on_a_replaced_lease(self):
        self.gate.owner = ("student", b"old")
        self.control.get.return_value = b"new"
        with self.assertRaisesRegex(ValueError, "所属运行已结束"):
            self.acquire()
        self.reserve.assert_not_called()
