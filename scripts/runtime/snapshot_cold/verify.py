"""双 Task 的学生详情首读对照。用 --sizes 指定并发人数，只操作本次随机 Compose 项目。"""
import argparse
import base64
import gzip
import hashlib
import hmac
import http.client
import json
import os
from pathlib import Path
import secrets
import shutil
import statistics
import subprocess
import time
from uuid import uuid4


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
OUT = ROOT / ".cache" / ("snapshotcold" + secrets.token_hex(5))
TASK_DIR = ROOT / "agent-training-backend/agent-training-service/service-task"
WORKLOAD = ROOT / "docs/examples/offline-workflow.json"
GRAPH = json.loads(WORKLOAD.read_bytes())["graph"]
MODES = ["DATABASE", "CACHE_ASIDE", "PROTECTED"]
ENV = dict(os.environ, PROBE_SECRET=secrets.token_hex(24), PROBE_MODE=MODES[0],
           PROBE_JAR=(OUT / "task.jar").as_posix())


def compose(*args, stdin=None, check=True):
    p = subprocess.run(["docker", "compose", "-p", OUT.name, "-f", str(HERE / "compose.yml"), *args],
                       input=stdin, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                       encoding="utf-8", errors="replace", env=ENV, timeout=150)
    if check and p.returncode:
        raise RuntimeError(p.stdout[-2600:].replace(ENV["PROBE_SECRET"], "[redacted]"))
    return p.stdout.strip()


def sql(statement):
    return compose("exec", "-T", "pg", "psql", "-qAtX", "-v", "ON_ERROR_STOP=1", "-U", "postgres", stdin=statement)


def redis(*args):
    return compose("exec", "-T", "redis", "redis-cli", "--raw", *args)


def token(role, identity):
    def b64(raw):
        return base64.urlsafe_b64encode(raw).rstrip(b"=")
    payload = {"sub": str(identity), "username": "fixture", "role": role, "type": "access",
               "exp": int(time.time()) + 7200}
    body = b64(b'{"alg":"HS256","typ":"JWT"}') + b"." + b64(json.dumps(payload).encode())
    return (body + b"." + b64(hmac.digest(ENV["PROBE_SECRET"].encode(), body, "sha256"))).decode()


TEACHER = token("teacher", uuid4())


def request(port, method, path, jwt, expected=200):
    conn = http.client.HTTPConnection("127.0.0.1", port, timeout=15)
    try:
        conn.request(method, path, headers={"Authorization": "Bearer " + jwt})
        resp = conn.getresponse()
        body = resp.read()
        assert resp.status == expected, (method, path, resp.status, body[:400])
        return json.loads(body) if body else {}
    finally:
        conn.close()


def publish(port, task):
    return request(port, "POST", f"/api/task/manage/{task}/publish", TEACHER)["data"]["publishedVersionId"]


def seed(port):
    # 仅准备教师草稿。发布、回调预热和学生读取都走业务 HTTP 入口。
    task = str(uuid4())
    template = json.dumps({"graph": GRAPH}, ensure_ascii=False)
    reference = json.loads(template)
    template = template.replace("'", "''")
    reference["graph"]["nodes"][0]["data"]["title"] = "teacher-only"
    answer = json.dumps(reference, ensure_ascii=False).replace("'", "''")
    sql(f"""INSERT INTO task_repository(id,name,description,workflow_mode,template_graph,reference_graph,sort_order)
        VALUES ('{task}','任务快照首读','平台离线工作流','workflow','{template}'::jsonb,'{answer}'::jsonb,17);""")
    start = time.perf_counter()
    version = publish(port, task)
    return task, version, round(1000 * (time.perf_counter() - start), 3)


def stats():
    return list(map(int, sql("""SELECT
      coalesce(sum(calls) FILTER (WHERE query ILIKE 'SELECT %AS snapshot FROM task_publication WHERE id IN (%'),0),
      coalesce(sum(calls) FILTER (WHERE lower(query) ~ '^select .*from task_repository' AND query NOT ILIKE '%for update%'),0)
      FROM pg_stat_statements WHERE dbid=(SELECT oid FROM pg_database WHERE datname=current_database())
      AND query NOT ILIKE '%pg_stat_statements%';""").split("|")))


def burst(task, version, students, workers):
    # HTTP 请求和计时均在同一 Docker 网络内，管理端 docker exec 开销不进入样本。
    args = json.dumps(dict(task=task, version=version, students=students, graph=GRAPH, workers=workers))
    return json.loads(compose("exec", "-T", "load", "python", "-B", "/load.py", stdin=args))


def measure(task, version, students, workers):
    before = stats()
    result = burst(task, version, students, workers)
    after = stats()
    result["snapshot_sql"], result["task_sql"] = [y - x for x, y in zip(before, after)]
    if not result["errors"]:
        assert result["task_sql"] == len(students), (task, result["task_sql"])
    return result


def key(task, version):
    return f"task:student-snapshot:v1:{task}:{version}"


def wait_until(check, label):
    last = None
    for _ in range(100):
        try:
            if check():
                return
        except (RuntimeError, OSError, AssertionError) as exc:
            last = str(exc)
        time.sleep(1)
    raise RuntimeError(f"{label} 未就绪: {last}")


def port_for(name, port):
    return int(compose("port", name, str(port)).rsplit(":", 1)[1])


def start_pair(mode, student):
    ENV["PROBE_MODE"] = mode
    compose("up", "-d", "--force-recreate", "--no-deps", "--pull", "never", "task-a", "task-b")
    ports = [port_for(name, 8081) for name in ("task-a", "task-b")]
    for port in ports:
        wait_until(lambda: request(port, "GET", "/api/task/list", student) is not None, "Task")
    return ports


def verify_visibility(ports, task, version, students):
    # 草稿被改、重新发布、旧热键仍存在及最后下架，均通过另一实例读取。
    sql(f"UPDATE task_repository SET description='revision two' WHERE id='{task}'")
    old = request(ports[1], "GET", "/api/task/" + task, students[0])["data"]
    assert old["description"] != "revision two" and old["publishedVersionId"] == version
    newer = publish(ports[0], task)
    assert newer != version
    assert request(ports[1], "GET", "/api/task/" + task, students[1])["data"]["description"] == "revision two"
    teacher = request(ports[1], "GET", "/api/task/" + task, TEACHER)["data"]
    assert teacher["referenceGraph"]["graph"]["nodes"][0]["data"]["title"] == "teacher-only"
    request(ports[0], "POST", f"/api/task/manage/{task}/unpublish", TEACHER)
    for port in ports:
        request(port, "GET", "/api/task/" + task, students[0], 403)


def main(sizes, workers, cycles, waves, check_outage):
    students = [token("student", uuid4()) for _ in range(max(sizes))]
    OUT.mkdir(parents=True)
    jar = OUT / "task.jar"
    shutil.copyfile(TASK_DIR / "target/service-task-0.0.1-SNAPSHOT.jar", jar)
    report = {"jar_sha256": hashlib.sha256(jar.read_bytes()).hexdigest(),
              "workload_sha256": hashlib.sha256(WORKLOAD.read_bytes()).hexdigest(), "rounds": [], "forced_cold": [],
              "sizes": sizes, "workers": workers, "cycles": cycles, "waves": waves}
    print(OUT, flush=True)
    try:
        compose("up", "-d", "--pull", "never", "pg", "redis", "load")
        wait_until(lambda: sql("select to_regclass('public.task_repository')") == "task_repository", "PostgreSQL")
        sql("CREATE EXTENSION IF NOT EXISTS pg_stat_statements")
        for cycle in range(cycles):
            # 前三轮拉丁方，后三轮反向，平衡每种模式的先后位置。
            start = cycle % len(MODES)
            order = MODES[start:] + MODES[:start]
            if cycle // len(MODES) % 2:
                order.reverse()
            for mode in order:
                ports = start_pair(mode, students[0])
                warm = seed(ports[0])[:2]
                for n in (min(sizes), max(sizes), max(sizes), min(sizes)):
                    result = burst(*warm, students[:n], workers)
                    assert result["ok"] == n, ("warmup", n, result["errors"][:5])
                last_versions = {}
                block = []
                for wave in range(waves):
                    pivot = (cycle + wave) % len(sizes)
                    for n in sizes[pivot:] + sizes[:pivot]:
                        task, version, publish_ms = seed(ports[wave % 2])
                        cache_key = key(task, version)
                        assert int(redis("EXISTS", cache_key)) == int(mode == "PROTECTED")
                        result = measure(task, version, students[:n], workers)
                        if not result["errors"]:
                            assert mode != "DATABASE" or result["snapshot_sql"] == n
                        # Redis 命令超时允许回源，大并发下按实际查询数记录。
                        row = dict(result, size=n, cycle=cycle, wave=wave, mode=mode, task=task,
                                   version=version, publish_ms=publish_ms)
                        report["rounds"].append(row)
                        block.append((n, result["ok"], result["p95_ms"]))
                        last_versions[n] = (task, version)
                if mode == "PROTECTED":
                    for n in sizes:
                        task, version = last_versions[n]
                        cache_key = key(task, version)
                        assert "teacher-only" not in redis("GET", cache_key)
                        assert redis("DEL", cache_key) == "1"
                        cold = measure(task, version, students[:n], workers)
                        report["forced_cold"].append(dict(cold, size=n, cycle=cycle))
                verify_visibility(ports, task, version, students)
                print(cycle, mode, block, flush=True)
                (OUT / "partial.json").write_text(json.dumps(report), encoding="utf-8")
        # 最后一组结束后单独进行 Redis 断连故障，不混入三组正式样本。
        if check_outage:
            ports = start_pair("PROTECTED", students[0])
            compose("stop", "redis")
            task, version, _ = seed(ports[0])
            report["outage"] = measure(task, version, students[:min(sizes)], workers)
            compose("start", "redis")
            wait_until(lambda: redis("PING") == "PONG", "Redis")
            wait_until(lambda: (request(ports[0], "GET", "/api/task/" + task, students[0]) and
                                redis("EXISTS", key(task, version)) == "1"), "缓存恢复")
            verify_visibility(ports, task, version, students)
        assert len({r["content_sha256"] for r in report["rounds"] if r["ok"]}) == 1
        report["visibility_checks"] = "passed for every block"
        (OUT / "result.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        for n in sizes:
            for mode in MODES:
                rows = [r for r in report["rounds"] if r["mode"] == mode and r["size"] == n]
                quantiles = [r["p95_ms"] for r in rows if r["p95_ms"] is not None]
                print(n, mode, "SQL", sum(r["snapshot_sql"] for r in rows),
                      "median burst P95", statistics.median(quantiles) if quantiles else None, flush=True)
    finally:
        with gzip.open(OUT / "services.log.gz", "wt", encoding="utf-8") as stream:
            stream.write(compose("logs", "--no-color", check=False).replace(ENV["PROBE_SECRET"], "[redacted]"))
        compose("down", "--volumes", "--remove-orphans")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sizes", type=int, nargs="+", default=[50])
    parser.add_argument("--workers", type=int, default=1)
    parser.add_argument("--cycles", type=int, default=3)
    parser.add_argument("--waves", type=int, default=3)
    parser.add_argument("--skip-outage", action="store_true")
    args = parser.parse_args()
    if (args.workers < 1 or min(args.sizes) < max(2, args.workers) or len(set(args.sizes)) != len(args.sizes)
            or args.cycles < 1 or args.waves < 1):
        parser.error("人数档须唯一且不少于工作进程数，轮数和每轮波数须为正数")
    main(args.sizes, args.workers, args.cycles, args.waves, not args.skip_outage)
