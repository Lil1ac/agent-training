"""本地双 Lab / 双 Dify 对照。结果写入 .cache，每次仅清理自己创建的 Compose 项目。"""
import hashlib
import json
import math
import os
import secrets
import subprocess
import time
from collections import Counter
from pathlib import Path
from uuid import uuid4

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
PROJECT = "labquota" + secrets.token_hex(4)
OUT = ROOT / ".cache" / PROJECT
ENV = dict(os.environ, PROBE_SECRET=secrets.token_hex(32), PROBE_TASK=str(uuid4()), PROBE_WORKSPACE=str(uuid4()),
           PROBE_ENABLED="false", PROBE_OUTPUT=OUT.as_posix())
PY = "/app/api/.venv/bin/python"
COMPOSE_FILES = [HERE / "compose.yml"]


def compose(*args, sql=None, check=True):
    cmd = ["docker", "compose", "-p", PROJECT, *[v for file in COMPOSE_FILES for v in ("-f", str(file))], *args]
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


def phase(label, count):
    compose("exec", "-T", "fixture", PY, "/bench/fixture.py", label, str(count))
    results = json.loads((OUT / label / "results.json").read_bytes())
    requests = {r["request_id"]: r for r in results}
    rows = json.loads(query("""
        SELECT coalesce(json_agg(json_build_object('id',id,'request', request_id,'status',status,
        'wait_ms', round(extract(epoch FROM dispatched_at-created_at)*1000, 2),
        'dispatches',dispatch_attempts) ORDER BY run_sequence),'[]') FROM lab_workflow_run;"""))
    rows = [r for r in rows if r["request"] in requests]
    calls = [json.loads(line) for line in (OUT / "calls.jsonl").read_text().splitlines()]
    calls = [c for c in calls if c["probe"].startswith(label + "-")]
    calls_by_probe = {c["probe"]: c for c in calls}
    assert len(rows) == len(calls_by_probe) == len(calls) == count
    for row in rows:
        result = requests[row["request"]]
        call = calls_by_probe[result["probe_id"]]
        assert [row["id"]] == result["run_ids"] and row["dispatches"] == 1
        assert row["status"] == ("SUCCEEDED" if call["status"] == 200 else "FAILED")
        # 跨实例中继可能在观察者读到开始帧前即已结束，原生运行表按同一个平台 runId 独立核对。
        native = json.loads(query(f"""SELECT json_agg(json_build_object('id',id,'status',status))
            FROM workflow_runs WHERE workflow_id='{row["id"]}'""", "dify"))
        assert len(native) == 1
        row.update(probe=call["probe"], model_status=call["status"], engine=call["engine"], window=call["window"],
                   dify_run=native[0]["id"], dify_status=native[0]["status"])
    return dict(submitted=count, success=sum(r["status"] == "SUCCEEDED" for r in rows),
                model_429=sum(c["status"] == 429 for c in calls), calls_after_replays=len(calls),
                wait_p95_ms=sorted(r["wait_ms"] for r in rows)[math.ceil(count * .95) - 1],
                by_engine=dict(Counter(c["engine"] for c in calls)), rows=rows)


def complex_cases():
    scenarios = {"sequence": (2, ["first", "second", "third", "fourth"]), "parallel": (2, ["left", "mid", "right"]),
                 "branch": (2, []), "loop": (2, ["body"] * 3), "retry": (2, ["retry"] * 2),
                 "callback": (2, ["callback", "inner"]), "skip": (1, [])}
    observations = {}
    for name, (count, steps) in scenarios.items():
        compose("exec", "-T", "fixture", PY, "/bench/fixture.py", "complex", name, str(count))
        requests = json.loads((OUT / name / "results.json").read_bytes())
        calls = [json.loads(line) for line in (OUT / "calls.jsonl").read_text().splitlines()]
        for index, result in enumerate(requests):
            run, = result["run_ids"]
            prefix = result["probe_id"] + ":"
            observed = [c for c in calls if c["probe"].startswith(prefix)]
            expected_steps = steps if name != "branch" else ["yes" if index == 0 else "no"]
            assert Counter(c["probe"][len(prefix):] for c in observed) == Counter(expected_steps), (name, observed)
            statuses = [c["status"] for c in observed]
            assert statuses == ([503, 200] if name == "retry" else [200] * len(expected_steps)), observed
            if name == "callback":
                assert {c["engine"] for c in observed} == {"A", "B"}
            # Dify 1.11.2 将有失败尝试的图记作 partial-succeeded，平台已有映射为 FAILED。
            state = query(f"SELECT status||':'||dispatch_attempts FROM lab_workflow_run WHERE id='{run}'")
            assert state == ("FAILED:1" if name == "retry" else "SUCCEEDED:1"), (run, state)
            native = query(f"SELECT status FROM workflow_runs WHERE workflow_id='{run}'", "dify")
            assert native == ("partial-succeeded" if name == "retry" else "succeeded"), (run, native)
            observations[run] = dict(probe=result["probe_id"], calls=observed, state=state, dify_status=native,
                                     dispatches=1, replay_extra_calls=0)
        print("已核对", name, count, flush=True)
    compose("exec", "-T", "fixture", PY, "/bench/fixture.py", "chat")
    chat = json.loads((OUT / "chat.json").read_bytes())
    calls = [json.loads(line) for line in (OUT / "calls.jsonl").read_text().splitlines()]
    actual = [c for c in calls if c["probe"].startswith("chat:")]
    assert [c["probe"] for c in actual] == ["chat:first", "chat:second", "chat:third", "chat:fourth"]
    assert all(c["status"] == 200 for c in actual)
    observations[chat["run"]] = dict(probe="chat", calls=actual, dify_status=chat["status"])
    compose("exec", "-T", "fixture", PY, "/bench/fixture.py", "cancel-active")
    run = json.loads((OUT / "cancel-active.json").read_bytes())["run"]
    time.sleep(4.1)
    calls = [json.loads(line) for line in (OUT / "calls.jsonl").read_text().splitlines()]
    actual = [c for c in calls if c["probe"].startswith("cancel-active:")]
    assert [c["probe"] for c in actual] == ["cancel-active:first", "cancel-active:second"], actual
    state = query(f"SELECT status||':'||dispatch_attempts FROM lab_workflow_run WHERE id='{run}'")
    assert state == "STOPPED:1", state
    observations[run] = dict(probe="cancel-active", calls=actual, state=state)
    measured = [c for row in observations.values() for c in row["calls"]]
    assert {c["engine"] for c in measured} == {"A", "B"}
    assert max(Counter(c["window"] for c in measured).values()) <= 2
    return observations


def main():
    # 此函数只用于配额验收；导入本模块的 RabbitMQ 实验仍使用自己的基线镜像。
    ENV.setdefault("QUOTA_DIFY_IMAGE", "agent-training/dify-quota-verification:per-call-v1")
    jar = ROOT / "agent-training-backend/agent-training-service/service-lab/target/service-lab-0.0.1-SNAPSHOT.jar"
    if not jar.is_file():
        raise FileNotFoundError("请先用 Maven package 构建 service-lab")
    OUT.mkdir(parents=True)
    print(OUT, flush=True)
    try:
        compose("up", "-d", "--pull", "never", "postgres", "redis", "fixture")
        ready(lambda: query("SELECT to_regclass('lab_workflow_run')") == "lab_workflow_run", "PostgreSQL")
        query("CREATE DATABASE dify")
        compose("run", "--rm", "--no-deps", "migration")
        query(f"INSERT INTO tenants(id,name) VALUES('{ENV['PROBE_WORKSPACE']}','quota fixture')", "dify")
        query("INSERT INTO dify_setups(version) VALUES('1.11.2') ON CONFLICT DO NOTHING", "dify")
        compose("up", "-d", "--pull", "never", "engine-a", "engine-b")
        for service in ("engine-a", "engine-b"):
            ready(lambda: compose("exec", "-T", "fixture", PY, "-c",
                  f"from urllib.request import urlopen;print(urlopen('http://{service}:5001/health',timeout=2).status)") == "200", service)
        report = {"lab_jar_sha256": hashlib.sha256(jar.read_bytes()).hexdigest(),
                  "engine_image": compose("images", "-q", "engine-a"),
                  "config": dict(labs=2, engines=2, model="fixture/quota-mock", window_seconds=4,
                                 max_requests=2, max_tokens=200, estimated_tokens=100, max_active=6, max_waiting=6)}
        for label in ("off", "on"):
            ENV["PROBE_ENABLED"] = str(label == "on").lower()
            compose("up", "-d", "--pull", "never", "lab-a", "lab-b")
            for service in ("lab-a", "lab-b"):
                ready(lambda: "Started LabApplication" in compose("logs", "--tail=100", service), service)
            assert phase("warm-" + label, 2)["success"] == 2
            report[label] = phase(label, 6)
            print(label, {k:v for k,v in report[label].items() if k != "rows"}, flush=True)
        assert report["off"]["model_429"] > 0 and report["on"]["success"] == 6
        report["complex"] = complex_cases()
        compose("exec", "-T", "redis", "redis-cli", "CLIENT", "PAUSE", "8000", "ALL")
        compose("exec", "-T", "fixture", PY, "/bench/fixture.py", "cancel")
        cancelled = json.loads((OUT / "cancelled.json").read_bytes())["runId"]
        time.sleep(9)
        state = query(f"SELECT status||':'||dispatch_attempts FROM lab_workflow_run WHERE id='{cancelled}'")
        assert state == "STOPPED:0" and '"cancelled"' not in (OUT / "calls.jsonl").read_text()
        assert "QueryTimeoutException" in compose("logs", "lab-a", "lab-b") or "RedisCommandTimeout" in compose("logs", "lab-a", "lab-b")
        report["redis_timeout_cancel"] = dict(run_id=cancelled, state=state, model_calls=0)
        (OUT / "result.json").write_text(json.dumps(report, indent=2) + "\n")
    finally:
        logs = compose("logs", "--no-color", check=False).replace(ENV["PROBE_SECRET"], "[secret]")
        (OUT / "services.log").write_text(logs, encoding="utf-8", errors="replace")
        compose("down", "--volumes", "--remove-orphans")


if __name__ == "__main__":
    main()
