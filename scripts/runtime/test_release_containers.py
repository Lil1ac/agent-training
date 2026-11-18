"""验证发布环境在 Docker 启动中断后清理本轮容器。"""

from subprocess import CompletedProcess, TimeoutExpired
import unittest
from unittest.mock import patch

import release_classroom_platform as classroom
import verify_release_smoke as smoke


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

    def test_cleanup_reports_any_other_docker_error(self):
        failure = CompletedProcess([], 1, b"", b"Error response from daemon: removal timed out")
        with patch.object(smoke, "docker", return_value=failure):
            with self.assertRaisesRegex(RuntimeError, "临时 Docker 容器清理失败"):
                with smoke.owned_container("release-fixture"):
                    pass


if __name__ == "__main__":
    unittest.main()
