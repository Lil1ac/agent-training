"""为每次审计验证启动独立的 Compose 项目。"""
import os
import secrets
import subprocess
import time
from pathlib import Path
from uuid import uuid4

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
PROJECT = "labaudit" + secrets.token_hex(4)
OUT = ROOT / ".cache" / PROJECT
ENV = dict(os.environ, PROBE_SECRET=secrets.token_hex(32), PROBE_TASK=str(uuid4()), PROBE_WORKSPACE=str(uuid4()),
           PROBE_OUTPUT=OUT.as_posix())
PY = "/app/api/.venv/bin/python"


def compose(*args, sql=None, check=True):
    cmd = ["docker", "compose", "-p", PROJECT, "-f", str(HERE / "compose.yml"), *args]
    p = subprocess.run(cmd, env=ENV, input=sql, text=True, encoding="utf-8", errors="replace",
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=240)
    if check and p.returncode:
        raise RuntimeError(p.stdout.replace(ENV["PROBE_SECRET"], "[secret]")[-3200:])
    return p.stdout.strip()


def query(sql, db="postgres"):
    return compose("exec", "-T", "postgres", "psql", "-qAtX", "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", db,
                   sql=sql)


def ready(check, label):
    for _ in range(120):
        try:
            if check():
                return
        except RuntimeError:
            pass
        time.sleep(1)
    raise RuntimeError(f"{label} 未就绪")
