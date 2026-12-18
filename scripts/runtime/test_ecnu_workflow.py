"""校方真实调用为显式入口。普通测试只传入临时配置和占位令牌。"""

from hashlib import sha256
from pathlib import Path
from subprocess import CompletedProcess
import tempfile
import unittest
from unittest.mock import patch
from uuid import uuid4

import verify_ecnu_workflow as campus
from release_classroom_platform import ClassroomPlatform, ROOT


class EcnuWorkflowTest(unittest.TestCase):
    def setUp(self):
        (ROOT / ".cache").mkdir(exist_ok=True)

    def test_ledger_reads_only_ordered_calls_from_the_current_pool(self):
        config = campus.Campus("ecnu-plus", "campus-fixture")
        name = f"agent-classroom-redis-{uuid4().hex}"
        platform = ClassroomPlatform("", {}, {}, quota_redis=name)
        pool = sha256(b"https://chat.ecnu.edu.cn/open/api/v1\ncampus-fixture").hexdigest()
        prefix = f"training:quota:{{{pool}}}:"
        first, second = uuid4(), uuid4()
        replies = [f'["{first}","{second}"]\n'.encode(),
                   b'["INTERACTIVE","CONFIRMED","ecnu-plus","18","2020"]\n'
                   b'["GRADING","ESTIMATED","ecnu-plus","15","1570"]\n']
        with patch.object(campus, "docker", side_effect=[CompletedProcess([], 0, data) for data in replies]) as read:
            rows = campus.campus_ledger(platform, config, 7)
        self.assertEqual(rows, [{"lane": "INTERACTIVE", "state": "CONFIRMED", "model": "ecnu-plus",
                                 "tokens": 18, "micros": 2020},
                                {"lane": "GRADING", "state": "ESTIMATED", "model": "ecnu-plus",
                                 "tokens": 15, "micros": 1570}])
        self.assertNotIn(config.key, repr(read.call_args_list))
        for call in read.call_args_list:
            self.assertEqual(call.args[:3], ("exec", "-i", name))
        self.assertEqual([call.kwargs["input_bytes"].decode() for call in read.call_args_list], [
            f"ZRANGE {prefix}calls 7 -1\n",
            "".join(f"HMGET {prefix}call:{ticket} workload state model tokens micros\n"
                    for ticket in [first, second])])

    def test_ledger_requires_an_isolated_instance_and_complete_records(self):
        config = campus.Campus("ecnu-plus", "campus-fixture")
        with patch.object(campus, "docker") as read:
            with self.assertRaises(AssertionError):
                campus.campus_ledger(ClassroomPlatform("", {}, {}, quota_redis="redis"), config)
            read.assert_not_called()
            platform = ClassroomPlatform("", {}, {}, quota_redis=f"agent-classroom-redis-{uuid4().hex}")
            read.side_effect = [CompletedProcess([], 0, f'["{uuid4()}"]\n'.encode()),
                                CompletedProcess([], 0, b'[null,null,null,null,null]\n')]
            with self.assertRaisesRegex(AssertionError, "缺少模型调用明细"):
                campus.campus_ledger(platform, config)

    def test_context_samples_hide_tail_codes_and_have_distinct_unicode_offsets(self):
        from course_catalog import CONTEXT_SAMPLES, catalog
        offsets = set()
        codes = set()
        for name, (_, size, code) in CONTEXT_SAMPLES.items():
            text = catalog(name)
            self.assertGreater(len(text.encode("utf8")), 4096)
            self.assertNotIn(code, text[:size])
            self.assertIn(code, text[-256:])
            self.assertNotIn(code, name)
            self.assertLess(len(text.encode("utf-16-le")) // 2, 8000)
            offsets.add(len(text) - 256)
            codes.add(code)
        self.assertEqual(len(offsets), 4)
        self.assertEqual(len(codes), 4)
        self.assertTrue(any(ord(c) > 65535 for name in CONTEXT_SAMPLES for c in catalog(name)))

    def test_reads_only_the_two_fields_and_does_not_echo_key(self):
        with tempfile.TemporaryDirectory(dir=ROOT / ".cache") as folder:
            file = Path(folder, ".env")
            file.write_text("IGNORED=hidden\nECNU_API_KEY=\"campus-fixture\" # 校方\n", encoding="utf-8-sig")
            config = campus.load_settings(file, {})
            self.assertEqual(config.chat, "ecnu-plus")
            self.assertEqual(config.key, "campus-fixture")
            self.assertNotIn("campus-fixture", repr(config))
            self.assertNotIn("IGNORED", vars(config))
            other = campus.load_settings(file, {"ECNU_CHAT_MODEL": "ecnu-max"})
            self.assertEqual(other.chat, "ecnu-max")

    def test_rejects_missing_or_ambiguous_settings_before_startup(self):
        with tempfile.TemporaryDirectory(dir=ROOT / ".cache") as folder:
            file = Path(folder, ".env")
            for sample in ("", "ECNU_API_KEY=", "ECNU_API_KEY=campus-fixture\nECNU_CHAT_MODEL=ecnu-decision",
                           "ECNU_API_KEY=campus-fixture\nWORKFLOW_MODEL_URL=http://127.0.0.1:9000"):
                file.write_text(sample, encoding="utf-8")
                with self.assertRaises(AssertionError) as err:
                    campus.load_settings(file, {})
                self.assertNotIn("campus-fixture", str(err.exception))

    def test_without_explicit_live_flag_no_file_or_external_service_is_used(self):
        from contextlib import redirect_stderr
        from io import StringIO
        with patch.object(campus, "load_settings") as config, redirect_stderr(StringIO()):
            with self.assertRaises(SystemExit):
                campus.main([])
            config.assert_not_called()
