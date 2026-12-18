"""验证发布环境在 Docker 启动中断后清理本轮容器。"""

from contextlib import redirect_stderr
from io import StringIO
from subprocess import CompletedProcess, TimeoutExpired
import unittest
from unittest.mock import patch

import release_classroom_platform as classroom
import verify_release_smoke as smoke


class ClassroomModeTest(unittest.TestCase):
    def test_model_and_lesson_fixtures_are_scoped_to_local_services(self):
        url = "http://127.0.0.1:11223"
        for values in [(), (url,), (url, url), (None, url)]:
            with self.subTest(values=values):
                settings = classroom.deployment_environment(*values)
                self.assertEqual(set(settings), {"SHUI_SHAN_BASE_URL", "SHUI_SHAN_FRONTEND_URL"})
        for values in [(url, "https://example.invalid"), ("https://example.invalid",),
                       ("http://127.0.0.1:9/path",), ("http://user@127.0.0.1:9",)]:
            with self.subTest(values=values), self.assertRaises(RuntimeError):
                classroom.deployment_environment(*values)


class ReleaseContainerCleanupTest(unittest.TestCase):
    def test_start_timeout_and_interrupt_attempt_cleanup_for_postgres_and_redis(self):
        for container in (lambda: smoke.database(b""), classroom.redis):
            for launch_error, cleanup_result in (
                (TimeoutExpired(["docker", "run"], 30), CompletedProcess([], 0, b"", b"")),
                (KeyboardInterrupt(), CompletedProcess([], 1, b"", b"Error: No such container")),
            ):
                with self.subTest(container=container.__name__, error=type(launch_error).__name__):
                    commands = []

                    def fake_docker(*args, **kwargs):
                        commands.append(args)
                        if args[0] == "run":
                            raise launch_error
                        return cleanup_result

                    with patch.object(smoke, "docker", side_effect=fake_docker), \
                            patch.object(classroom, "docker", side_effect=fake_docker):
                        with self.assertRaises(type(launch_error)) as failure:
                            with container():
                                self.fail("中断的容器未完成启动")

                    self.assertIs(failure.exception, launch_error)
                    self.assertEqual(len(commands), 2)
                    launch = commands[0]
                    name = launch[launch.index("--name") + 1]
                    self.assertEqual(commands[1], ("rm", "--force", "--volumes", name))

    def test_cleanup_retries_timed_out_removal_only_for_the_same_container(self):
        error = TimeoutExpired(["docker", "rm"], 30)
        absent = CompletedProcess([], 1, b"", b"no such container")
        with patch.object(smoke, "docker", side_effect=[error, absent]) as docker:
            with smoke.owned_container("release-fixture"):
                pass
        self.assertEqual(docker.call_count, 2)
        self.assertEqual([call.args for call in docker.call_args_list],
                         [("rm", "--force", "--volumes", "release-fixture")] * 2)

    def test_cleanup_timeout_preserves_first_failure_and_reports_owned_resource(self):
        output = StringIO()
        cause = AssertionError("未返回预期节点")
        error = TimeoutExpired(["docker", "rm", "private_argument"], 30)
        with patch.object(smoke, "docker", side_effect=error) as docker, redirect_stderr(output):
            with self.assertRaises(AssertionError) as failure:
                with smoke.owned_container("release-fixture"):
                    raise cause
        self.assertIs(failure.exception, cause)
        self.assertEqual(docker.call_count, 2)
        self.assertIn("release-fixture", output.getvalue())
        self.assertNotIn("private_argument", output.getvalue())

    def test_cleanup_reports_any_other_docker_error(self):
        failure = CompletedProcess([], 1, b"", b"Error response from daemon: removal timed out")
        with patch.object(smoke, "docker", return_value=failure):
            with self.assertRaisesRegex(RuntimeError, "临时 Docker 容器清理失败"):
                with smoke.owned_container("release-fixture"):
                    pass


if __name__ == "__main__":
    unittest.main()
