"""执行网关的凭据、请求限制、断连与容量分离，无需 Docker。"""

from contextlib import contextmanager
from http.client import HTTPConnection
import json
from threading import Event, Thread
import unittest

from server import Runner, settings
from execution import JobError


class FakeExecutor:
    def __init__(self):
        self.entered, self.release = Event(), Event()
        self.calls = []

    def run(self, kind, raw, disconnected):
        self.calls.append(kind)
        if kind == "python3":
            self.entered.set()
            self.release.wait(5)
        return {"kind": kind}


class RunnerTests(unittest.TestCase):
    code = "c" * 32
    documents = "d" * 32

    def test_no_shared_or_public_token(self):
        for options in ({}, {"RUNNER_CODE_TOKEN": "tiny"},
                        {"RUNNER_CODE_TOKEN": self.code, "RUNNER_DOCUMENT_TOKEN": self.code}):
            with self.assertRaises(ValueError):
                settings(options)

    @contextmanager
    def server(self):
        self.executor = FakeExecutor()
        with Runner(0, self.executor, self.code, self.documents, 1, 1) as server:
            self.port = server.server_port
            worker = Thread(target=server.serve_forever, args=(0.05,))
            worker.start()
            try:
                yield
            finally:
                self.executor.release.set()
                server.shutdown()
                worker.join(2)

    def post(self, kind, token, body=b'{"code":"return","inputs":{}}', *, detail=False):
        with_document = kind == "pdf"
        client = HTTPConnection("127.0.0.1", self.port, timeout=5)
        try:
            client.request("POST", ("/v1/documents/" if with_document else "/v1/code/") + kind, body,
                           {"Authorization": "Bearer " + token, "Content-Type":
                               "application/octet-stream" if with_document else "application/json"})
            result = client.getresponse()
            response = json.loads(result.read())
            return (result.status, response) if detail else result.status
        finally:
            client.close()

    def test_before_dispatch(self):
        with self.server():
            self.assertEqual(self.post("pdf", self.code), 401)
            self.assertEqual(self.post("javascript", self.documents), 401)
            self.assertEqual(self.post("javascript", self.code, b"{}"), 422)
            self.assertEqual(self.post("javascript", self.code, b"x" * 131073), 413)
            self.assertEqual(self.post("other", self.code), 404)
            self.assertEqual(self.executor.calls, [])

    def test_script_error_only_returns_the_category_and_safe_line(self):
        with self.server():
            def syntax_error(*_):
                raise JobError("syntax_error", 2)

            self.executor.run = syntax_error
            self.assertEqual(self.post("javascript", self.code, detail=True),
                             (422, {"error": "syntax_error", "line": 2}))

    def test_capacity_isolated(self):
        with self.server():
            result = []
            worker = Thread(target=lambda: result.append(self.post("python3", self.code)))
            worker.start()
            self.assertTrue(self.executor.entered.wait(2))
            self.assertEqual(self.post("javascript", self.code), 429)
            self.assertEqual(self.post("pdf", self.documents), 200)
            self.executor.release.set()
            worker.join(2)
            self.assertEqual(result, [200])
            self.assertEqual(self.post("javascript", self.code), 200)


if __name__ == "__main__":
    unittest.main()
