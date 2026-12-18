"""本地接入前的无损检查与备份；不停止服务，不修改数据库。

备份包含业务数据，只写入被 Git 忽略的 .cache，禁止提交或分享。
"""
from __future__ import annotations

import datetime as dt
import hashlib
import json
import pathlib
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
CACHE = ROOT / ".cache/local-runtime-deployment"


def docker(*args: str, data: bytes | None = None) -> bytes:
    result = subprocess.run(["docker", *args], input=data, capture_output=True)
    if result.returncode:
        # docker 参数和错误输出可能包含环境凭据，不在异常中回显。
        raise RuntimeError(f"Docker {args[0]} failed; exit={result.returncode}")
    return result.stdout


def inspect(name: str) -> dict:
    return json.loads(docker("inspect", name))[0]


def database(name: str) -> tuple[str, str]:
    env = dict(item.split("=", 1) for item in inspect(name)["Config"]["Env"])
    return env.get("POSTGRES_USER", "postgres"), env.get("POSTGRES_DB", "postgres")


def sql(statement: str, container: str = "agent_training_postgres") -> str:
    user, db = database(container)
    return docker("exec", "-i", container, "psql", "-U", user, "-d", db,
                  "-At", "-v", "ON_ERROR_STOP=1", data=statement.encode()).decode().strip()


def check() -> dict:
    columns = sql("""SELECT table_name || '.' || column_name
        FROM information_schema.columns WHERE table_schema='public' AND (
          (table_name='student_workflow' AND column_name IN
            ('graph_revision','last_run_sequence','submitted_run_id')) OR
          (table_name='lab_workflow_run' AND column_name IN
            ('stop_requested_at','status','terminal_event')))
        ORDER BY 1;""").splitlines()
    tables = sql("SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY 1;").splitlines()
    counts = {}
    for table in tables:
        # 表名只取自 PostgreSQL 目录并按标识符转义，不拼接外部输入。
        quoted = '"' + table.replace('"', '""') + '"'
        counts[table] = int(sql(f"SELECT count(*) FROM {quoted};"))
    run_state = json.loads(sql("""SELECT json_build_object(
        'running', count(*) FILTER (WHERE status='RUNNING'),
        'audit_pending', count(*) FILTER (WHERE audit_payload IS NOT NULL),
        'stop_pending', count(*) FILTER (WHERE stop_requested_at IS NOT NULL AND terminal_event IS NULL))
        FROM lab_workflow_run;""")) if "lab_workflow_run" in tables else None
    return {"checked_at": dt.datetime.now().astimezone().isoformat(), "row_counts": counts,
            "required_columns": columns, "run_state": run_state}


def backup() -> None:
    stamp = dt.datetime.now().strftime("%Y%m%d-%H%M%S")
    target = CACHE / stamp
    target.mkdir(parents=True, exist_ok=False)
    manifest = {"created_at": dt.datetime.now().astimezone().isoformat(), "databases": []}
    container, filename = "agent_training_postgres", "platform.dump"
    user, db = database(container)
    dump = docker("exec", container, "pg_dump", "-U", user, "-d", db, "-Fc")
    (target / filename).write_bytes(dump)
    # 校验归档目录可读；这不是恢复演练，文档不得将其写成已验证完整恢复。
    listing = docker("exec", "-i", container, "pg_restore", "--list", data=dump)
    assert b"TABLE DATA" in listing, "Backup must include business data"
    manifest["databases"].append({"container": container, "database": db,
                                  "file": filename, "bytes": len(dump),
                                  "sha256": hashlib.sha256(dump).hexdigest(),
                                  "archive_readable": True})
    snapshot = check()
    (target / "before.json").write_text(json.dumps(snapshot, indent=2), encoding="utf-8")
    (target / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(json.dumps({"backup_directory": str(target), **manifest, "snapshot": snapshot}, indent=2))


if __name__ == "__main__":
    if sys.argv[1:] == ["backup"]:
        backup()
    elif sys.argv[1:] == ["check"]:
        print(json.dumps(check(), indent=2))
    else:
        raise SystemExit("Usage: python scripts/runtime/local_deployment.py backup|check")
