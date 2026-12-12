"""对同一正式查榜 API 施加固定到达率，自动结算写入与读压并行。只使用 environment.connect 的隔离数据库。"""
import argparse
import concurrent.futures
import hashlib
import json
import math
import os
from pathlib import Path
import subprocess
import sys
import threading
import time
import uuid

import httpx
import psutil
import redis
from psycopg.types.json import Jsonb
from environment import PORTS, ROOT, connect, state, url, workdir

sys.path.insert(0, str(ROOT / "scripts/runtime"))
from verify_run_chain import user_headers

HERE = Path(__file__).parent
MODES = ["DATABASE", "TOP_CACHE", "ZSET"]
# 每项分别为每场人数、同时开考场数、总查榜 RPS。
PROFILES = {
    "class": (60, 1, 6),
    "cohort": (300, 1, 60),
    "large": (3000, 1, 600),
    "parallel": (300, 10, 600),
    "giant": (10000, 1, 600),
    "middle": (5000, 1, 600),
    "xlarge": (30000, 1, 600),
    "smallhot": (300, 1, 600),
    "largeslow": (3000, 1, 60),
    "tenk5s": (10000, 1, 2000),
}
OWNER = uuid.uuid5(uuid.NAMESPACE_DNS, "exam-bench-teacher")
CASES = [
    {
        "name": "用例一",
        "status": "PASSED",
        "checks": [],
        "judgments": [{"code": "logic", "status": "PASSED", "message": "符合", "evidence": "样例"}],
    },
    {"name": "用例二", "status": "FAILED", "checks": []},
]


def student(seat):
    return uuid.UUID(hashlib.md5(("exam-bench-seat-" + str(seat)).encode()).hexdigest())


def percentile(values, p):
    if not values:
        return None
    return round(sorted(values)[max(0, math.ceil(len(values) * p) - 1)], 2)


def seed(db, n, max_settlements, public=True):
    exam, task, version = uuid.uuid4(), uuid.uuid4(), uuid.uuid4()
    with db.transaction():
        db.execute(
            """INSERT INTO lab_exam(id,owner_id,title,starts_at,ends_at,public_test)
               VALUES(%s,%s,%s,now()-interval '1 hour',CASE WHEN %s THEN NULL ELSE now()+interval '1 day' END,%s)""",
            (exam, OWNER, "公开测试压测" if public else "合成考试", public, public),
        )
        db.execute("INSERT INTO lab_exam_question VALUES(%s,%s,%s,'新交卷',0,40)", (exam, task, version))
        db.execute(
            "INSERT INTO lab_exam_question SELECT %s,gen_random_uuid(),gen_random_uuid(),'已评题 '||i,i,50 FROM generate_series(1,3) i",
            (exam,),
        )
        db.execute(
            """INSERT INTO lab_exam_candidate(exam_id,student_id,seat,score,graded,public_score,public_graded)
                   SELECT %s,md5('exam-bench-seat-'||i)::uuid,i,s,g,s,g FROM generate_series(1,%s) i
                   CROSS JOIN LATERAL (SELECT CASE WHEN i%%11=0 THEN 0 ELSE ((i*73)%%151)*100 END s,
                       CASE WHEN i%%11=0 THEN 0 ELSE 3 END g) base""",
            (exam, n),
        )
        db.execute(
            """INSERT INTO lab_exam_score_event(exam_id,version,seat,score,graded)
                   SELECT exam_id,row_number() OVER(ORDER BY seat),seat,score,graded FROM lab_exam_candidate
                   WHERE exam_id=%s AND graded>0""",
            (exam,),
        )
        db.execute(
            "UPDATE lab_exam SET board_version=(SELECT count(*) FROM lab_exam_score_event WHERE exam_id=%s) WHERE id=%s",
            (exam, exam),
        )
        results = []
        for i in range(min(n, max_settlements)):
            seat = (i * 47) % n + 1
            run, prog = uuid.uuid4(), uuid.uuid4()
            who = student(seat)
            db.execute(
                "INSERT INTO student_workflow(id,user_id,task_id,task_version_id,exam_id) VALUES(%s,%s,%s,%s,%s)",
                (prog, who, task, version, exam),
            )
            db.execute(
                """INSERT INTO lab_workflow_run(id,progress_id,user_id,task_id,task_version_id,mode,request_id,request_hash,graph_revision,graph_data,status,reconcile_at)
                       VALUES(%s,%s,%s,%s,%s,'standard',%s,'bench',0,'{}','SUCCEEDED',now())""",
                (run, prog, who, task, version, run),
            )
            db.execute("INSERT INTO lab_workflow_submission(submitted_run_id) VALUES(%s)", (run,))
            db.execute(
                "INSERT INTO lab_workflow_evaluation(submitted_run_id,evaluation_type,status) VALUES(%s,'GENERIC','RUNNING')",
                (run,),
            )
            results.append(run)
    return str(exam), results


def settle(db, run):
    # 压测只模拟 Worker 写回最终用例，使用数据库的正式计分触发器。
    return db.execute(
        """UPDATE lab_workflow_evaluation SET status='FAILED',total_cases=%s,case_results=%s
           WHERE submitted_run_id=%s AND status IN ('RUNNING','ERROR')""",
        (len(CASES), Jsonb(CASES), run),
    ).rowcount == 1


def board(client, base, exam, seat):
    response = client.get(
        base + "/api/lab/tests/" + exam + "/board", headers=user_headers(str(student(seat)))
    )
    result = response.json()
    if result.get("code") != 200:
        raise ValueError((response.status_code, result))
    return result["data"]


def wait_index(db, cache, exam):
    version = db.execute("SELECT board_version FROM lab_exam WHERE id=%s", (exam,)).fetchone()[0]
    deadline = time.monotonic() + 100
    while int(cache.get("exam:{" + exam + "}:rank2:version") or -1) < version:
        if time.monotonic() >= deadline:
            raise TimeoutError("等待索引版本 " + exam)
        time.sleep(0.02)
    return version


def check(db, cache, client, exams, mode, n):
    memory = 0
    for exam in exams:
        expected = db.execute(
            "SELECT seat,score,graded,rank() OVER(ORDER BY score DESC) FROM lab_exam_candidate WHERE exam_id=%s AND graded>0 ORDER BY score DESC,seat DESC",
            (exam,),
        ).fetchall()
        top = [dict(zip(["seat", "score", "graded", "rank"], row)) for row in expected[:50]]
        by_seat = {r[0]: dict(zip(["seat", "score", "graded", "rank"], r)) for r in expected}
        if mode == "ZSET":
            wait_index(db, cache, exam)
            prefix = "exam:{" + exam + "}:rank2:"
            scores = cache.zrevrange(prefix + "scores", 0, -1, withscores=True)
            grades = cache.hgetall(prefix + "graded")
            assert [(int(s), int(v), int(grades[s])) for s, v in scores] == [r[:3] for r in expected]
            memory += sum(cache.memory_usage(prefix + k) or 0 for k in ["scores", "graded", "version"])
        for seat in set([1, 11, n, max(1, n // 2), expected[0][0]]):
            b = board(client, url(PORTS[mode]), exam, seat)
            assert (b["top"], b.get("mine")) == (top, by_seat.get(seat)), (
                mode,
                seat,
                b.get("mine"),
                by_seat.get(seat),
            )
        if mode == "TOP_CACHE":
            version = db.execute("SELECT board_version FROM lab_exam WHERE id=%s", (exam,)).fetchone()[0]
            memory += cache.memory_usage(f"exam:{{{exam}}}:top:{version}") or 0
    return memory


def redis_cpu(cache):
    stats = cache.info("cpu")
    return stats["used_cpu_user"] + stats["used_cpu_sys"]


def pg_cpu():
    container = os.environ.get("EXAM_BENCH_PG_CONTAINER")
    if not container:
        return 0
    if not container.startswith("agent-exam-bench-pg-"):
        raise ValueError("需要隔离压测容器")
    values = subprocess.check_output(
        ["docker", "exec", container, "cat", "/sys/fs/cgroup/cpu.stat"], text=True
    )
    return int(dict(line.split() for line in values.strip().splitlines())["usage_usec"]) / 1_000_000


def counters(client, mode):
    endpoint = url(PORTS[mode]) + "/actuator/metrics/exam.board.cache.reads"
    values = []
    for result in ["hit", "fallback"]:
        response = client.get(
            endpoint, params={"tag": "result:" + result}, headers=user_headers(str(OWNER), "admin")
        )
        response.raise_for_status()
        body = response.json()
        values.append(int(body.get("data", body)["measurements"][0]["value"]))
    return values


def run_one(args, name, mode, repeat):
    n, count, rate = PROFILES[name]
    output = workdir()
    test = output / f"{args.label}-{name}-{mode}-{repeat}"
    os.environ["JWT_SECRET"] = state()["secret"]
    cache = redis.Redis(host="127.0.0.1", port=int(os.environ["EXAM_BENCH_REDIS_PORT"]))
    # 三个实例共用一个测试库。A/B 期间挂起隔离的 C 进程，排除其后台索引成本。
    proc = psutil.Process(state()["pids"]["ZSET"])
    assert "--server.port=" + str(PORTS["ZSET"]) in proc.cmdline()
    with connect() as db, httpx.Client(trust_env=False, timeout=12) as client:
        if mode != "ZSET":
            proc.suspend()
        try:
            writes = (
                round(args.settlement_rate * (args.warm + args.seconds))
                if args.settlement_rate
                else max(3, round((args.warm + args.seconds) / max(0.5, 60 / rate)))
            )
            if writes > count * n:
                raise ValueError("本场待结算答卷数量不足")
            fixtures = [seed(db, n, math.ceil(writes / count), not args.legacy_roster) for _ in range(count)]
            exams = [x[0] for x in fixtures]
            # 其他方案的夹具不再读 ZSet，不让历史轮次触发本轮重建。
            if mode != "ZSET":
                db.execute(
                    "UPDATE lab_exam SET indexed_version=board_version WHERE id=ANY(%s::uuid[])",
                    (exams,),
                )
            db.execute("VACUUM (ANALYZE) lab_exam_candidate")
            if mode == "ZSET":
                for exam in exams:
                    wait_index(db, cache, exam)
            check(db, cache, client, exams, mode, n)
            roster = output / "roster.json"
            roster.write_text(
                json.dumps([user_headers(str(student(i)))["Authorization"] for i in range(1, n + 1)])
            )
            raw = test.with_suffix(".raw.json")
            env = dict(
                os.environ,
                BASE=url(PORTS[mode]),
                BOARD_ROUTE="exams" if args.legacy_roster else "tests",
                EXAMS=",".join(exams),
                ROSTER=roster.as_posix(),
                RATE=str(rate),
                WARM=str(args.warm),
                SECONDS=str(args.seconds),
                RESULT=raw.as_posix(),
                GRADED=str(n - n // 11),
                K6_NO_USAGE_REPORT="true",
            )
            all_runs = [
                (exam, run)
                for batch in zip(*[f[1] for f in fixtures])
                for (exam, _), run in zip(fixtures, batch)
            ]
            reports = []
            write_latency = []
            lag = []
            errors = []
            stop = threading.Event()

            # 按固定节奏向隔离库写入各份答卷的用例结论。
            def writer():
                try:
                    with connect() as conn:
                        interval = (args.warm + args.seconds) / writes
                        start = time.monotonic() + 1.0

                        def write_result(exam, run):
                            sent = time.monotonic()
                            with connect() as writer_db:
                                if not settle(writer_db, run):
                                    raise RuntimeError(f"答卷 {run} 未结算")
                            ack = time.monotonic()
                            reports.append(run)
                            write_latency.append(1000 * (ack - sent))
                            if mode == "ZSET" and not args.settlement_rate:
                                wait_index(conn, cache, exam)
                                lag.append(1000 * (time.monotonic() - ack))

                        # 集中结算的到达节奏独立于榜单索引确认，避免慢方案自动降低写入压力。
                        with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
                            jobs = []
                            for j, (exam, run) in enumerate(all_runs[:writes]):
                                if stop.wait(max(0, start + j * interval - time.monotonic())):
                                    break
                                if args.settlement_rate:
                                    jobs.append(pool.submit(write_result, exam, run))
                                else:
                                    write_result(exam, run)
                            for job in jobs:
                                job.result()
                except Exception as exc:
                    errors.append(str(exc))

            thread = threading.Thread(target=writer)
            cpu = psutil.Process(state()["pids"][mode])
            before = cpu.cpu_times()
            pg_start = pg_cpu()
            redis_start = redis_cpu(cache)
            hits_start = counters(client, mode)
            pg_before = db.execute(
                "SELECT tup_returned,blks_read,blks_hit FROM pg_stat_database WHERE datname=current_database()"
            ).fetchone()
            t = time.monotonic()
            thread.start()
            try:
                with test.with_suffix(".k6.log").open("w", encoding="utf-8") as log:
                    subprocess.run(
                        [os.environ["EXAM_BENCH_K6"], "run", "--quiet", str(HERE / "load.js")],
                        stdout=log,
                        stderr=subprocess.STDOUT,
                        env=env,
                        check=True,
                    )
            except BaseException:
                stop.set()
                raise
            finally:
                # 正常结束时等最后一批已排期写入抵达；读写计时器的微小相位差不能截断写流量。
                thread.join()
            elapsed = time.monotonic() - t
            after = cpu.cpu_times()
            pg_end = pg_cpu()
            redis_end = redis_cpu(cache)
            hits_end = counters(client, mode)
            pg_after = db.execute(
                "SELECT tup_returned,blks_read,blks_hit FROM pg_stat_database WHERE datname=current_database()"
            ).fetchone()
            result = json.loads(raw.read_text())
            if errors:
                raise ValueError(errors)
            if len(reports) < min(writes, len(all_runs)):
                raise ValueError(("未完全结算", len(reports), writes))
            memory = check(db, cache, client, exams, mode, n)
            result.update(
                profile=name,
                mode=mode,
                round=repeat,
                people=n,
                exams=count,
                rate=rate,
                seconds=args.seconds,
                writes=len(reports),
                settlement_p95_ms=percentile(write_latency, 0.95),
                ack_to_index_p99_ms=percentile(lag, 0.99),
                redis_bytes=memory,
                jvm_cpu_cores=round(
                    (after.user - before.user + after.system - before.system) / elapsed, 3
                ),
                read_hits=hits_end[0] - hits_start[0],
                read_fallbacks=hits_end[1] - hits_start[1],
                pg_cpu_cores=round((pg_end - pg_start) / elapsed, 3),
                redis_cpu_cores=round((redis_end - redis_start) / elapsed, 3),
                db_tuples=pg_after[0] - pg_before[0],
                db_read=pg_after[1] - pg_before[1],
                db_hit=pg_after[2] - pg_before[2],
            )
            test.with_suffix(".json").write_text(json.dumps(result, ensure_ascii=False))
            print(name, mode, repeat, json.dumps(result, ensure_ascii=False), flush=True)
        finally:
            if mode != "ZSET":
                if "exams" in locals():
                    db.execute(
                        "UPDATE lab_exam SET indexed_version=board_version WHERE id=ANY(%s::uuid[])",
                        (exams,),
                    )
                proc.resume()


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument(
        "--profiles",
        nargs="+",
        choices=PROFILES,
        default=["class", "cohort", "large", "parallel", "giant"],
    )
    p.add_argument("--legacy-roster", action="store_true", help="复现名单制历史基线")
    p.add_argument("--modes", nargs="+", choices=MODES, default=MODES)
    p.add_argument("--rounds", type=int, default=3)
    p.add_argument("--seconds", type=int, default=30)
    p.add_argument("--warm", type=int, default=8)
    p.add_argument("--label", default="bench")
    p.add_argument("--settlement-rate", "--review-rate", type=float, default=0, help="用于集中核分验证，每秒固定写入的自动评测结论数")
    args = p.parse_args()
    for rep in range(1, args.rounds + 1):
        modes = args.modes[(rep - 1) % len(args.modes) :] + args.modes[: (rep - 1) % len(args.modes)]
        for profile in args.profiles:
            for mode in modes:
                run_one(args, profile, mode, rep)
