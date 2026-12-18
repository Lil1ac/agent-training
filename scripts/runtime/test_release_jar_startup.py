"""验证启动失败的有限诊断不会包含原始 JVM 日志。"""

from io import BytesIO
import unittest
from unittest.mock import Mock, patch

import verify_release_smoke as smoke


class ReleaseJarStartupTest(unittest.TestCase):
    def test_management_listener_does_not_override_business_port(self):
        output = (b"Tomcat started on port 18084\nTomcat started on port 18184\n"
                  b"Started LabApplication in 12.3 seconds\n")
        process = Mock(stdout=BytesIO(output), poll=Mock(return_value=None))
        with patch.object(smoke.subprocess, "Popen", return_value=process):
            env = {"SERVER_PORT": "18084", "MANAGEMENT_SERVER_PORT": "18184"}
            with smoke.start_jar("java", "lab", "lab.jar", ".", env) as ready:
                self.assertEqual("http://127.0.0.1:18084", ready())

    def test_reports_known_reasons_and_exit_code_without_raw_log(self):
        examples = (
            (b"Could not reserve enough space for the heap: test-secret", ("JVM 无法预留或提交内存",)),
            (b"java.lang.OutOfMemoryError: unable to create native thread: test-secret",
             ("OutOfMemoryError", "JVM 线程创建失败")),
            (b"Web server failed to start. Port 9000 was already in use. test-secret", ("端口绑定失败",)),
            (b"org.springframework.beans.factory.BeanCreationException: test-secret\n"
             b"Caused by: org.postgresql.util.PSQLException: test-secret\n"
             b"Could not resolve placeholder 'spring.datasource.url' in test-secret",
             ("BeanCreationException", "PSQLException", "缺少配置项 spring.datasource.url")),
            (b"Unknown error with test-secret", ("无已知启动错误特征",)),
        )
        for output, expected_reasons in examples:
            with self.subTest(reasons=expected_reasons):
                process = Mock(stdout=BytesIO(output), poll=Mock(return_value=37), wait=Mock(return_value=37))
                with patch.object(smoke.subprocess, "Popen", return_value=process):
                    with smoke.start_jar("java", "execution", "execution.jar", ".", {}) as ready:
                        with self.assertRaises(RuntimeError) as failure:
                            ready()
                message = str(failure.exception)
                self.assertIn("execution JAR", message)
                self.assertIn("退出码 37", message)
                for reason in expected_reasons:
                    self.assertIn(reason, message)
                self.assertNotIn("test-secret", message)


if __name__ == "__main__":
    unittest.main()
