"""验证响应关闭时的执行资源回收，无需 Dify、Redis 或模型服务。"""

import unittest
from contextlib import ExitStack

from werkzeug.wrappers import Response

from engine_run_context import EngineRunStream
from runtime_capacity import RunCapacity


class EngineRunStreamTest(unittest.TestCase):
    def test_close_still_releases_slot_when_an_earlier_cleanup_fails(self):
        for failure in ("body", "stop", "native"):
            with self.subTest(failure=failure):
                calls = []
                slots = RunCapacity(1)
                self.assertTrue(slots.acquire())

                def step(name):
                    calls.append(name)
                    if name == failure:
                        raise RuntimeError(name)

                class StreamBody:
                    def __iter__(self):
                        yield "data: ready\n\n"

                    def close(self):
                        step("body")

                def release():
                    step("worker joined")
                    slots.release()

                cleanup = ExitStack()
                cleanup.callback(release)
                cleanup.callback(step, "native")
                cleanup.callback(step, "stop")

                response = Response(EngineRunStream(StreamBody(), cleanup))
                wsgi_stream = response.get_app_iter({"REQUEST_METHOD": "POST"})
                # 客户端可以在读取首个事件前断开。无论哪一步抛错，仍应回收执行位。
                with self.assertRaisesRegex(RuntimeError, failure):
                    wsgi_stream.close()
                wsgi_stream.close()

                self.assertEqual(calls, ["body", "stop", "native", "worker joined"])
                self.assertEqual(slots.snapshot()["active"], 0)
                self.assertTrue(slots.acquire())

    def test_stream_preserves_sse_body_and_closes_after_iteration(self):
        calls = []
        cleanup = ExitStack()
        cleanup.callback(calls.append, "released")
        response = Response(EngineRunStream(iter(["data: ready\n\n"]), cleanup))
        wsgi_stream = response.get_app_iter({"REQUEST_METHOD": "POST"})

        self.assertEqual(list(wsgi_stream), [b"data: ready\n\n"])
        self.assertEqual(calls, [])

        wsgi_stream.close()
        self.assertEqual(calls, ["released"])


if __name__ == "__main__":
    unittest.main()
