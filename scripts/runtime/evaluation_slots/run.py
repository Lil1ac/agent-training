"""从仓库根运行。所有数据和容器限于本轮随机命名的隔离 Compose 项目。"""
import json
import hashlib
import os
import secrets
import shutil
import subprocess
import sys
import time
from pathlib import Path
from uuid import uuid4

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
PROJECT = "evalslots" + secrets.token_hex(4)
OUT = ROOT / ".cache" / PROJECT
ENV = dict(os.environ, PROBE_SECRET=secrets.token_hex(32), PROBE_WORKSPACE=str(uuid4()), PROBE_TASK=str(uuid4()),
           PROBE_OUTPUT=OUT.as_posix(), AUDIT_DIFY_IMAGE=os.environ.get("AUDIT_DIFY_IMAGE", "agent-training/dify-eval-slots:local"),
           EVAL_BENCH_ANSWERS="32" if {"--larger-burst", "--compare-cases"} & set(sys.argv) else "8")
PY = "/app/api/.venv/bin/python"


def compose(*args, sql=None, timeout=360):
    cmd = ["docker", "compose", "-p", PROJECT, "-f", str(HERE / "compose.yml"), *args]
    result = subprocess.run(cmd, env=ENV, input=sql, capture_output=True, text=True, encoding="utf-8",
                            errors="replace", timeout=timeout)
    if result.returncode:
        raise RuntimeError((result.stdout + result.stderr).replace(ENV["PROBE_SECRET"], "[secret]")[-4000:])
    return result.stdout.strip()


def query(sql, db="postgres"):
    return compose("exec", "-T", "postgres", "psql", "-qAtX", "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", db, sql=sql)


def ready(check):
    for _ in range(100):
        try:
            if check():
                return
        except RuntimeError:
            pass
        time.sleep(1)
    raise TimeoutError("服务未就绪")


def main():
    OUT.mkdir(parents=True)
    replay = Path(sys.argv[sys.argv.index("--replay-from") + 1]) if "--replay-from" in sys.argv else None
    if replay:
        batch = json.loads((replay / "batch.json").read_text())
        ENV.update(PROBE_TASK=batch["task"], PROBE_WORKSPACE=batch["workspace"])
    print(OUT, flush=True)
    try:
        compose("up", "-d", "--pull", "never", "postgres", "redis", "fixture")
        # 初始化脚本使用的临时 postmaster 仅监听 Unix socket。等 TCP 就绪再建 Dify 数据库。
        ready(lambda: compose("exec", "-T", "postgres", "pg_isready", "-h", "127.0.0.1", "-U", "postgres")
              and query("SELECT to_regclass('lab_evaluation_budget')") == "lab_evaluation_budget")
        query("CREATE DATABASE dify")
        if replay:
            # 单独恢复进度及运行单，按外键顺序保留上一版本相同的工作流、输入与 run ID。
            for table in ("student_workflow", "lab_workflow_run"):
                dump = (replay / (table + ".sql")).read_text(encoding="utf-8")
                # 项目触发器按应用连接的默认 search_path 查询同 schema 的进度表。
                query(dump.replace("set_config('search_path', '', false)", "set_config('search_path', 'public', false)"))
            shutil.copyfile(replay / "runs.json", OUT / "runs.json")
        compose("run", "--rm", "--no-deps", "migration")
        query(f"INSERT INTO tenants(id,name) VALUES('{ENV['PROBE_WORKSPACE']}','evaluation')", "dify")
        compose("up", "-d", "--pull", "never", "engine-a", "lab-a", "lab-b")
        for service in ("lab-a", "lab-b"):
            ready(lambda: "Started LabApplication" in compose("logs", "--tail=150", service))
        ready(lambda: compose("exec", "-T", "fixture", PY, "-c",
              "from urllib.request import urlopen; print(urlopen('http://engine-a:5001/health', timeout=2).status)") == "200")
        if "--compare-cases" in sys.argv:
            jar = Path(ENV.get("EVAL_BENCH_LAB_JAR", ROOT / "agent-training-backend/agent-training-service/service-lab/target/service-lab-0.0.1-SNAPSHOT.jar"))
            batch = dict(task=ENV["PROBE_TASK"], workspace=ENV["PROBE_WORKSPACE"],
                         jar_sha256=hashlib.sha256(jar.read_bytes()).hexdigest(), image=ENV["AUDIT_DIFY_IMAGE"])
            (OUT / "batch.json").write_text(json.dumps(batch, indent=2))
            print(compose("exec", "-T", "fixture", PY, "/bench/bench.py", "install" if replay else "prepare"), flush=True)
            if not replay:
                for table in ("student_workflow", "lab_workflow_run"):
                    dump = compose("exec", "-T", "postgres", "pg_dump", "-U", "postgres", "--data-only",
                                   "--no-owner", "--table", table, "postgres")
                    (OUT / (table + ".sql")).write_text(dump, encoding="utf-8")
            print("Frozen batch ready", flush=True)
            action = "confirm-two" if "--confirm-two" in sys.argv else "compare"
            if "--pair-waves" in sys.argv:
                action = "pair-waves-reverse" if "--control-first" in sys.argv else "pair-waves"
            print(compose("exec", "-T", "fixture", PY, "/bench/bench.py", action, timeout=800), flush=True)
            return
        # advisory lock 在数据库级共享，仅隔离 schema 仍会与正在轮询的两台 Lab 争抢领取锁。
        query("CREATE DATABASE lab_case_regression")
        port = compose("port", "postgres", "5432").rsplit(":", 1)[1]
        settings = dict(os.environ, LAB_RUN_TEST_JDBC_URL=f"jdbc:postgresql://127.0.0.1:{port}/lab_case_regression",
                        LAB_RUN_TEST_DB_USER="postgres", LAB_RUN_TEST_DB_PASSWORD=ENV["PROBE_SECRET"])
        with (OUT / "postgres-tests.log").open("w") as log:
            subprocess.run([shutil.which("mvn"), "-o", "-f", str(ROOT / "agent-training-backend/pom.xml"), "-pl",
                            "agent-training-service/service-lab", "-am", "-Dtest=WorkflowRunPostgresTest",
                            "-Dsurefire.failIfNoSpecifiedTests=false", "test"], env=settings, stdout=log,
                           stderr=subprocess.STDOUT, check=True)
        print("PostgreSQL regression passed", flush=True)
        actions = ["prepare"] if "--faults-only" in sys.argv else ["prepare", "measure"]
        for action in actions:
            print(compose("exec", "-T", "fixture", PY, "/bench/bench.py", action, timeout=700), flush=True)
        if "--larger-burst" not in sys.argv:
            verify_crashes()
    finally:
        try:
            (OUT / "services.log").write_text(compose("logs", "--no-color", "--tail=350", "lab-a", "lab-b",
                                                       "engine-a", "fixture").replace(ENV["PROBE_SECRET"], "[secret]"), encoding="utf-8")
        finally:
            compose("down", "-v", "--remove-orphans")


def verify_crashes():
    # 只向随机项目中唯一在线的领取进程发 SIGKILL。两次均保留 PG、Dify 和另一实例。
    report = {}
    lease_table = ("lab_workflow_evaluation_case" if query("SELECT to_regclass('lab_workflow_evaluation_case')")
                   else "lab_workflow_evaluation")
    for stage, verdict in [("prepare", "PASSED"), ("execute", "ERROR")]:
        compose("stop", "lab-b")
        compose("start", "lab-a")
        ready(lambda: compose("exec", "-T", "fixture", PY, "-c",
              "import httpx;print(httpx.get('http://lab-a:8084/actuator/health',timeout=2).status_code)") in ("200","503","401"))
        model_log = OUT / "model.jsonl"
        pos = model_log.stat().st_size
        flag = OUT / ("hold-" + stage)
        flag.touch()
        compose("exec", "-T", "fixture", PY, "/bench/bench.py", "fault-submit")
        ready(lambda: (OUT / ("entered-" + stage)).exists())
        compose("kill", "-s", "SIGKILL", "lab-a")
        gate = query(f"SELECT prepared_token IS NOT NULL FROM {lease_table} WHERE status='RUNNING'")
        assert gate == ("t" if stage == "prepare" else "f"), (stage, gate)
        flag.unlink()
        # 令测试租约立即过期；状态迁移仍由另一台真实 Lab 完成。
        query(f"UPDATE {lease_table} SET claim_until=now() WHERE status='RUNNING'")
        compose("start", "lab-b")
        ready(lambda: query("SELECT status FROM lab_workflow_evaluation") == verdict)
        with model_log.open("rb") as stream:
            stream.seek(pos)
            hidden = [json.loads(line)["probe"] for line in stream]
        if stage == "prepare":
            assert sorted(hidden) == ["hidden-0", "hidden-1", "hidden-2"], (stage, hidden)
        else:
            # 此注入只开放一个评测位，首例进入引擎后无法确认终态，其余两例没有执行。
            assert hidden == ["hidden-0"], (stage, hidden)
            if lease_table == "lab_workflow_evaluation_case":
                assert query("SELECT jsonb_array_length(case_results)=total_cases AND total_cases=3 "
                             "FROM lab_workflow_evaluation") == "t"
        assert query("SELECT count(*) FROM lab_workflow_submission") == "1"
        report[stage] = dict(status=verdict, model_calls=hidden, submissions=1)
    (OUT / "faults.json").write_text(json.dumps(report, indent=2))
    print(report, flush=True)


if __name__ == "__main__":
    main()
