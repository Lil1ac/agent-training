"""使用本轮生成的独立目录，任何连接都不复用日常实例。"""

import os
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from local_postgres import postgres_instance
from verify_release_smoke import ROOT


class IsolatedPostgresTest(unittest.TestCase):
    def test_transient_windows_directory_lock_does_not_hide_the_result(self):
        from local_postgres import remove_stopped_cluster
        cache = (ROOT / ".cache").resolve()
        cache.mkdir(exist_ok=True)
        with TemporaryDirectory(prefix="classroom-pg-", dir=cache) as directory:
            path = Path(directory)
            busy = OSError("临时文件尚未释放")
            busy.winerror = 145
            with patch("local_postgres.shutil.rmtree", side_effect=[busy, None]) as remove:
                remove_stopped_cluster(path, cache)
                self.assertEqual(remove.call_count, 2)
            (path / "data").mkdir()
            (path / "data" / "postmaster.pid").touch()
            with self.assertRaises(RuntimeError):
                remove_stopped_cluster(path, cache)
            self.assertTrue(path.exists())

    def test_requires_explicit_postgresql_tools(self):
        with TemporaryDirectory(dir=ROOT) as empty:
            with self.assertRaisesRegex(RuntimeError, "PostgreSQL"):
                with postgres_instance(empty, b"SELECT 1;"):
                    self.fail("不能回退到 PATH 或默认实例")

    @unittest.skipUnless(os.environ.get("TEST_POSTGRES_BIN"), "需指定本机 PostgreSQL 工具目录")
    def test_ephemeral_cluster_does_not_reuse_role_secrets_or_leak_after_failure(self):
        with self.assertRaisesRegex(ValueError, "模拟验收失败"):
            with postgres_instance(os.environ["TEST_POSTGRES_BIN"], b"CREATE TABLE marker (id int);") as (db, cfg):
                work = db.work
                self.assertTrue(work.is_relative_to((ROOT / ".cache").resolve()))
                self.assertRegex(cfg["SPRING_DATASOURCE_URL"], r"^jdbc:postgresql://127\.0\.0\.1:\d+/verification$")
                self.assertNotIn(cfg["SPRING_DATASOURCE_PASSWORD"], repr(db))
                self.assertEqual(db.sql(b"SELECT count(*) FROM marker;"), "0")
                self.assertEqual(db.sql(b"SHOW listen_addresses;"), "127.0.0.1")
                self.assertEqual(db.sql(b"SHOW password_encryption;"), "scram-sha-256")
                raise ValueError("模拟验收失败")
        self.assertFalse(Path(work).exists())
