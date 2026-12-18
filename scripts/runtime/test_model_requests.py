"""回环计数器只用于合成数据，不读模型密钥，不重发不确定的推理。"""

import unittest
from unittest.mock import patch

import httpx

from verify_independent_workflow import local_services, run_twice


class ModelRequestsTest(unittest.TestCase):
    def test_counting_forwards_only_completions_to_explicit_loopback_port(self):
        with patch("verify_independent_workflow.httpx.post", return_value=httpx.Response(
                429, content=b'{"error":"busy"}')) as provider:
            with local_services(lesson_only=True, model_port=12345) as (url, events), \
                    httpx.Client(base_url=url, trust_env=False) as client:
                body = b'{"model":"fixture","messages":[]}'
                reply = client.post("/v1/chat/completions", content=body, headers={"Authorization": "ignored"})
                self.assertEqual((reply.status_code, reply.json()), (429, {"error": "busy"}))
                self.assertEqual(events, ["/v1/chat/completions"])
                self.assertEqual(client.post("/v1/embeddings", json={}).status_code, 404)
                self.assertEqual(client.post("/lesson", json={"keyword": "7"}).json(), {"keyword": "7"})
            provider.assert_called_once()
            args, kwargs = provider.call_args
            self.assertEqual(args, ("http://127.0.0.1:12345/v1/chat/completions",))
            self.assertEqual(kwargs["content"], body)
            self.assertFalse(kwargs["trust_env"])
            self.assertFalse(kwargs["follow_redirects"])
            self.assertEqual(kwargs["headers"], {"Content-Type": "application/json"})

    def test_identical_reply_does_not_hide_new_model_requests(self):
        for first, second in ((1, 0), (1, 1), (0, 1)):
            calls, events = iter([first, second]), []

            def execute(*args, **kwargs):
                events.extend(["/v1/chat/completions"] * next(calls))
                return "run", {"outputs": {"answer": "42"}}

            with self.subTest(first=first, second=second), patch("verify_independent_workflow.run", side_effect=execute):
                if first == 1 and second == 0:
                    run_twice(None, {}, {}, events=events, expected=["/v1/chat/completions"])
                else:
                    with self.assertRaises(AssertionError):
                        run_twice(None, {}, {}, events=events, expected=["/v1/chat/completions"])
