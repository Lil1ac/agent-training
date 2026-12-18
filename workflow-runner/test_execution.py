"""无容器的契约回归。设置 RUNNER_INTEGRATION=1 后另跑真实 Linux 容器。"""

import json
import os
import subprocess
import unittest
from uuid import uuid4
from unittest.mock import patch

from execution import Executor, JobError, load_json, payload, plan


class ContractTests(unittest.TestCase):
    def test_isolation_is_fixed_on_trusted_side(self):
        for kind in ["python3", "javascript"]:
            command = plan(kind, "trusted", {}, "").command
            for arg in ("--read-only", "--network=none", "--cap-drop=ALL", "--security-opt=no-new-privileges",
                        "--pids-limit=32", "--user=65534:65534", "--log-driver=none", "--pull=never", "--init"):
                self.assertIn(arg, command)
            self.assertNotIn("--privileged", command)
            docker_flags = command[:next(i for i, value in enumerate(command) if "@sha256:" in value)]
            self.assertFalse(set(docker_flags).intersection({"-v", "-e", "--mount", "--env", "--env-file"}))

    def test_runner_retains_control_over_job_lifetime(self):
        for kind in ("python3", "javascript", "pdf"):
            job = plan(kind, "trusted", {"document": "sha256:" + "a" * 64}, "")
            self.assertEqual(job.command[:2], ["docker", "create"])
            self.assertIn("timeout", job.command)
            self.assertIn("--env=HTTPS_PROXY=", job.command)
            self.assertIn("--env=http_proxy=", job.command)

    def test_failed_removal_quarantines_runner_until_recovery(self):
        executor = Executor("test", {}, "")
        cid = "d" * 64
        with patch("subprocess.run", return_value=subprocess.CompletedProcess([], 1)), \
                patch.object(executor, "_containers", return_value=[cid]):
            with self.assertRaisesRegex(JobError, "cleanup_uncertain"):
                executor._remove(cid)
            with self.assertRaisesRegex(JobError, "executor_unavailable"):
                executor.run("python3", b"")
        with patch.object(executor, "_containers", return_value=[]):
            executor.recover()
            self.assertFalse(executor.quarantined.is_set())

    def test_request_cannot_change_launch_command(self):
        with self.assertRaises(JobError):
            plan("python", "name", {}, "")
        with self.assertRaises(JobError):
            payload("python3", b'{"code":"x","inputs":{},"image":"other"}')
        for invalid in [b"null", b'{"a":2,"a":1}', b'{"a":NaN}', b'{"a":1e888}', b"{} {}"]:
            with self.subTest(invalid=invalid), self.assertRaises(JobError):
                load_json(invalid)


@unittest.skipUnless(os.environ.get("RUNNER_INTEGRATION") == "1", "需本机 Docker 和固定版本镜像")
class ContainerTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.executor = Executor("test-" + uuid4().hex, {}, "")

    def execute(self, language, code):
        request = json.dumps({"code": code, "inputs": {"a": 6, "b": 7, "word": "完整"}}).encode()
        return self.executor.run(language, payload(language, request))

    def test_real_python_and_javascript(self):
        for language, code in (
                ("python3", "def main(inputs):\n    print('ignored')\n    return {'value': inputs['a'] * inputs['b'], 'text': inputs['word']}"),
                ("javascript", "function main({a,b,word}) { console.log('ignored'); return {value: a*b, text: word} }")):
            with self.subTest(language=language):
                self.assertEqual(self.execute(language, code), {"value": 42, "text": "完整"})

    def test_actual_user_and_disconnected_job(self):
        code = """def main(inputs):
    import os
    return {'uid': os.getuid(), 'gid': os.getgid(),
            'has_secrets': any(os.environ.get(k) for k in ('RUNNER_CODE_TOKEN','HTTP_PROXY','https_proxy'))}
"""
        self.assertEqual(self.execute("python3", code), {"uid": 65534, "gid": 65534, "has_secrets": False})
        cancelled = iter([False, False, False, True])
        body = json.dumps({"code": "def main(inputs):\n    import time\n    time.sleep(30)", "inputs": {}}).encode()
        with self.assertRaisesRegex(JobError, "disconnected"):
            self.executor.run("python3", body, lambda: next(cancelled, True))
        self.assertEqual(self.executor._containers(), [])

    def test_only_line_and_fixed_error_category_cross_the_boundary(self):
        for language, code, reason, line in (
                ("python3", "def main(inputs):\n    return private +", "syntax_error", 2),
                ("javascript", "function main(inputs) {\n    const privateValue = ;\n}", "syntax_error", 2),
                ("python3", "def solve(inputs):\n    return {}", "missing_entry", None),
                ("javascript", "const solve = x => x;", "missing_entry", None),
                ("python3", "def main(inputs):\n    raise ValueError('private')", "script_failed", 2),
                ("javascript", "function main(inputs) {\n  throw Error('private')\n}", "script_failed", 2)):
            with self.subTest(language=language, reason=reason):
                with self.assertRaises(JobError) as failure:
                    self.execute(language, code)
                self.assertEqual((failure.exception.reason, failure.exception.line), (reason, line))
                self.assertNotIn("private", str(failure.exception))

    def test_failure_and_cleanup(self):
        for code, reason in [
            ("def main(inputs):\n    raise ValueError('private')", "script_failed"),
            ("def main(inputs):\n    return {'text': 'x' * 100000}", "output_limit"),
            ("def main(inputs):\n    import time\n    time.sleep(40)", "deadline"),
            ("def main(inputs):\n    return 7", "invalid_output")
        ]:
            with self.subTest(reason=reason), self.assertRaises(JobError) as failure:
                self.execute("python3", code)
            self.assertEqual(failure.exception.reason, reason)
        leftover = subprocess.check_output(["docker", "ps", "-aq", "--filter",
                                            "label=" + self.executor.label], timeout=15)
        self.assertEqual(leftover.strip(), b"")


if __name__ == "__main__":
    unittest.main()
