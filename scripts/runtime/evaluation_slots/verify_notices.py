"""用随机 Compose 项目验证站内信。依赖已打包的 Lab、Execution、User 和本地 Dify 评测镜像。"""
import os
import subprocess
import shutil
import sys

import run


def main():
    run.OUT.mkdir(parents=True)
    run.ENV["EVAL_BENCH_ANSWERS"] = "2"
    # 并行 worker 使用按 submissionId/caseIndex 定位的引擎入口。
    run.ENV["AUDIT_DIFY_IMAGE"] = os.environ.get("AUDIT_DIFY_IMAGE", "agent-training/dify-eval-cases:local")
    def compose(*args, sql=None, timeout=360):
        command = ["docker", "compose", "-p", run.PROJECT, "-f", str(run.HERE / "compose.yml"),
                   "-f", str(run.HERE / "notice.compose.yml"), *args]
        result = subprocess.run(command, env=run.ENV, input=sql, capture_output=True, text=True,
                                encoding="utf-8", errors="replace", timeout=timeout)
        if result.returncode:
            raise RuntimeError((result.stdout + result.stderr).replace(run.ENV["PROBE_SECRET"], "[secret]")[-3500:])
        return result.stdout.strip()

    def sql(statement, database="postgres"):
        return compose("exec", "-T", "postgres", "psql", "-qAtX", "-v", "ON_ERROR_STOP=1",
                       "-U", "postgres", "-d", database, sql=statement)

    def probe(stage):
        print(compose("exec", "-T", "fixture", run.PY, "/bench/notice_probe.py", stage), flush=True)

    try:
        compose("up", "-d", "--pull", "never", "postgres", "redis", "broker", "fixture")
        run.ready(lambda: compose("exec", "-T", "postgres", "pg_isready", "-h", "127.0.0.1")
                  and sql("SELECT to_regclass('lab_submission_notice_outbox')") == "lab_submission_notice_outbox")
        for db in ("dify", "execution", "users", "tasks"):
            sql("CREATE DATABASE " + db)
        for db, service in (("users", "user"), ("execution", "execution"), ("tasks", "task")):
            schema = run.ROOT / f"agent-training-backend/agent-training-service/service-{service}/src/main/resources/schema.sql"
            sql(schema.read_text(encoding="utf-8"), db)
        compose("run", "--rm", "--no-deps", "migration")
        sql(f"INSERT INTO tenants(id,name) VALUES('{run.ENV['PROBE_WORKSPACE']}','notice test')", "dify")
        compose("up", "-d", "--pull", "never", "engine-a", "users", "execution", "tasks", "lab-a")
        for service, app in [("users", "User"), ("execution", "Execution"), ("tasks", "Task"), ("lab-a", "Lab")]:
            run.ready(lambda: "Started " + app + "Application" in compose("logs", "--tail=200", service))
        run.ready(lambda: compose("exec", "-T", "fixture", run.PY, "-c",
                  "from urllib.request import urlopen; print(urlopen('http://engine-a:5001/health',timeout=2).status)") == "200")
        probe("auto")
        run.ready(lambda: sql("SELECT count(*) FROM execution_trace", "execution") == "2")
        assert sql("SELECT count(*) FROM user_run_notice", "users") == "0"
        compose("stop", "broker")
        probe("submit-error")
        assert sql("SELECT count(*) FROM lab_submission_notice_outbox") == "2"
        compose("start", "broker")
        probe("delivery")
        if "--browser" in sys.argv:
            browser_env = dict(run.ENV, JWT_SECRET=run.ENV["PROBE_SECRET"],
                               LAB_PORT=compose("port", "lab-a", "8084").rsplit(":", 1)[1],
                               USER_PORT=compose("port", "users", "8086").rsplit(":", 1)[1])
            subprocess.run([shutil.which("node"), str(run.HERE / "notice_browser.cjs")], env=browser_env, check=True)
        print("两次试跑已通过审计归档，未产生试跑站内信。", flush=True)
    except Exception:
        print(sql("SELECT status,reason,total_cases FROM lab_workflow_evaluation"), flush=True)
        print(sql("SELECT kind,count(*) FROM lab_submission_notice_outbox GROUP BY kind"), flush=True)
        print(sql("SELECT kind,count(*) FROM user_submission_notice GROUP BY kind", "users"), flush=True)
        raise
    finally:
        (run.OUT / "notice-services.log").write_text(
            compose("logs", "--tail=120", "users", "execution", "tasks", "lab-a", "fixture").replace(run.ENV["PROBE_SECRET"], "[secret]"),
            encoding="utf-8")
        compose("down", "-v", "--remove-orphans")


if __name__ == "__main__":
    main()
