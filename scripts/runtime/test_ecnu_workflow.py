"""校方真实调用为显式入口。普通测试只传入临时配置和占位令牌。"""

from pathlib import Path
import tempfile
import unittest

import verify_ecnu_workflow as campus
from release_classroom_platform import ROOT


class EcnuWorkflowTest(unittest.TestCase):
    def setUp(self):
        (ROOT / ".cache").mkdir(exist_ok=True)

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
        from unittest.mock import patch
        from contextlib import redirect_stderr
        from io import StringIO
        with patch.object(campus, "load_settings") as config, redirect_stderr(StringIO()):
            with self.assertRaises(SystemExit):
                campus.main([])
            config.assert_not_called()
