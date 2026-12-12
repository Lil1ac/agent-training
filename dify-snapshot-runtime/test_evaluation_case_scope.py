"""在 Dify 镜像中核对正式评测互斥范围，使用内存锁和空响应，无需外部服务。"""

import unittest
from contextlib import ExitStack
from types import SimpleNamespace
from unittest.mock import patch
from uuid import uuid4

from flask import Flask, Response

import graph_engine_bridge as bridge
from runtime_capacity import RunCapacity


class EvaluationCaseScopeTest(unittest.TestCase):
    def test_cases_keep_original_identity_and_share_capacity_with_student_runs(self):
        app = Flask(__name__)
        user, submission, task = uuid4(), uuid4(), uuid4()
        body = dict(user=str(user), task_id=str(task), mode="workflow",
                    graph=dict(nodes=[dict(id="start")], edges=[]))
        # 即使把正式提交信息塞进普通请求体，也只能进入原有学员互斥范围。
        body.update(submission_id=str(submission), case_index=9)
        locks = {}
        callers = []

        def acquire(key, value, **_):
            if key in locks:
                return False
            locks[key] = value
            return True

        def release(script, count, key, value):
            if locks.get(key) == value:
                del locks[key]

        def generate(run, snapshot, cleanup):
            callers.append(snapshot.user)
            return Response(["data: ready\n\n"], mimetype="text/event-stream")

        capacity = RunCapacity(4)
        with ExitStack() as stack:
            stack.enter_context(patch.object(bridge, "RUN_SLOTS", capacity))
            stack.enter_context(patch.object(bridge, "configured_workspace", return_value="workspace"))
            stack.enter_context(patch.object(bridge, "db"))
            stack.enter_context(patch.object(bridge, "redis_client", SimpleNamespace(set=acquire, eval=release)))
            stack.enter_context(patch.object(bridge, "graph_run", return_value=SimpleNamespace(
                lifecycle=SimpleNamespace(worker=None))))
            stack.enter_context(patch.object(bridge, "start_generation", side_effect=generate))

            def request_run(*case):
                with app.test_request_context(method="POST", json=dict(body, run_id=str(uuid4()))):
                    response = bridge.run_graph(*case)
                stack.callback(response.close)
                return response

            first = request_run(submission, 0)
            self.assertIn("workflow_running", request_run(submission, 0).get_data(as_text=True))
            request_run(submission, 1)
            request_run()
            self.assertIn("workflow_running", request_run().get_data(as_text=True))
            request_run(uuid4(), 0)
            self.assertIn("runtime_busy", request_run(submission, 2).get_data(as_text=True))
            self.assertEqual(capacity.snapshot()["active"], 4)
            self.assertEqual(callers, [user] * 4)
            first.close()
            request_run(submission, 0)
            self.assertEqual(capacity.snapshot()["active"], 4)
        self.assertFalse(locks)
        self.assertEqual(capacity.snapshot()["active"], 0)


if __name__ == "__main__":
    unittest.main()
