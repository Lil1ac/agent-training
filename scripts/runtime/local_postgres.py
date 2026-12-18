"""无容器验收用的临时 PostgreSQL，只接受已安装的二进制目录，不接收数据库地址。"""

from contextlib import contextmanager
from dataclasses import dataclass, field
import os
from pathlib import Path
import runpy
import secrets
import shutil
import socket
import subprocess
import time
from tempfile import mkdtemp

from verify_release_smoke import ROOT, SYSTEM_ENV_KEYS


@dataclass(frozen=True)
class LocalPostgres:
    tools: Path
    work: Path
    port: int
    password: str = field(repr=False)

    def command(self, program, *args, payload=None):
        # 不能继承 PGHOST、PGDATABASE、PGOPTIONS、PGSERVICE 或模型凭据。
        environment = {k: v for k, v in os.environ.items() if k.upper() in SYSTEM_ENV_KEYS}
        if program == "psql":
            environment.update(PGPASSWORD=self.password, PGCLIENTENCODING="UTF8", PGCONNECT_TIMEOUT="8")
        command = [str(self.tools / (program + (".exe" if os.name == "nt" else ""))), *args]
        # Windows 上 postgres 会继承 pg_ctl 打开的管道。等待管道 EOF 会误等到数据库关机。
        result = subprocess.run(command, cwd=self.work, env=environment, input=payload,
                                stdin=subprocess.DEVNULL if payload is None else None,
                                stdout=subprocess.PIPE if program == "psql" else subprocess.DEVNULL,
                                stderr=subprocess.DEVNULL, timeout=90,
                                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        if result.returncode:
            raise RuntimeError(f"临时 PostgreSQL {program} 执行失败，退出码 {result.returncode}")
        return (result.stdout or b"").decode("utf-8", errors="replace").strip()

    def sql(self, text, database="verification"):
        return self.command("psql", "-X", "-qAtw", "-v", "ON_ERROR_STOP=1", "-h", "127.0.0.1", "-p",
                            str(self.port), "-U", "postgres", "-d", database, "-f", "-", payload=text)

    def prepare_roles(self):
        # 复用容器验收中的授权清单和 SQL，直接由本轮指定的 psql 执行。
        roles = runpy.run_path(str(ROOT / "scripts/database/service_roles.py"))
        self.sql(roles["build_sql"]("apply").encode("utf-8"))


def remove_stopped_cluster(work, cache):
    # Windows 在 pg_ctl 已确认退出后仍可能短暂占用数据文件。重试前重新核对范围与进程标记。
    for attempt in range(5):
        if (work.resolve().parent != cache or not work.name.startswith("classroom-pg-")
                or work.resolve() != work or (work / "data" / "postmaster.pid").exists()):
            raise RuntimeError("未能确认本次临时 PostgreSQL 已退出，保留测试目录")
        try:
            shutil.rmtree(work)
            return
        except OSError as error:
            if getattr(error, "winerror", None) not in (5, 32, 145) or attempt == 4:
                raise
            time.sleep(0.1 * (2 ** attempt))


@contextmanager
def postgres_instance(bin_dir, schema):
    tools = Path(bin_dir).resolve()
    suffix = ".exe" if os.name == "nt" else ""
    if not all((tools / (program + suffix)).is_file() for program in ("initdb", "postgres", "pg_ctl", "psql")):
        raise RuntimeError("请指定包含 initdb、pg_ctl、postgres 和 psql 的 PostgreSQL 工具目录")
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    cache = (ROOT / ".cache").resolve()
    if cache.parent != ROOT.resolve():
        raise RuntimeError("临时 PostgreSQL 目录必须位于本工作区")
    cache.mkdir(exist_ok=True)
    work = Path(mkdtemp(dir=cache, prefix="classroom-pg-")).resolve()
    db = LocalPostgres(tools, work, port, secrets.token_hex(24))
    data = work / "data"
    try:
        # Windows 的 initdb 需要真实口令文件。只放本轮随机口令，初始化后立即移除。
        pwfile = work / "init.password"
        pwfile.write_text(db.password + "\n", encoding="ascii")
        try:
            db.command("initdb", "-D", str(data), "-U", "postgres", "--encoding=UTF8", "--locale=C",
                       "--auth=scram-sha-256", "--pwfile=" + str(pwfile), "--no-sync")
        finally:
            pwfile.unlink(missing_ok=True)
        (data / "postgresql.auto.conf").write_text(
            f"port = {port}\nlisten_addresses = '127.0.0.1'\nunix_socket_directories = ''\n"
            "max_connections = 64\nshared_buffers = '16MB'\nlog_min_error_statement = 'panic'\n", encoding="ascii")
        db.command("pg_ctl", "start", "-w", "-t", "45", "-D", str(data), "-l", str(work / "postgres.log"))
        db.sql(b"CREATE DATABASE verification;", "postgres")
        db.sql(schema)
        yield db, {"SPRING_DATASOURCE_URL": f"jdbc:postgresql://127.0.0.1:{port}/verification",
                   "SPRING_DATASOURCE_USERNAME": "postgres", "SPRING_DATASOURCE_PASSWORD": db.password}
    finally:
        # 只回收本函数创建的随机目录。停止失败时保留现场，避免清理正在使用的实例。
        if (data / "postmaster.pid").exists():
            db.command("pg_ctl", "stop", "-m", "fast", "-w", "-t", "45", "-D", str(data))
        remove_stopped_cluster(work, cache)
