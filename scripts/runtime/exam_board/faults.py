"""验证榜单缓存丢键和暂停时 PostgreSQL 回源、并发结算幂等与索引恢复。"""
import concurrent.futures
import json
import os
import subprocess
import time

import httpx
import redis
from bench import board, check, seed, settle, wait_index
from environment import PORTS, connect, state, url, workdir


def run():
    os.environ["JWT_SECRET"] = state()["secret"]
    cache = redis.Redis(host="127.0.0.1", port=int(os.environ["EXAM_BENCH_REDIS_PORT"]))
    container = os.environ["EXAM_BENCH_REDIS_CONTAINER"]
    if not container.startswith("agent-exam-bench-redis-"):
        raise ValueError("需要独立考试 Redis 容器")
    address = subprocess.check_output(["docker", "port", container, "6379/tcp"], text=True)
    if "127.0.0.1:" + os.environ["EXAM_BENCH_REDIS_PORT"] not in address:
        raise ValueError("容器端口不匹配")
    with connect() as db, httpx.Client(timeout=10, trust_env=False) as client:
        exam, runs = seed(db, 3000, 2)
        wait_index(db, cache, exam)
        base = url(PORTS["ZSET"])
        before = board(client, base, exam, 1)
        def settle_once():
            with connect() as writer:
                return settle(writer, runs[0])

        with concurrent.futures.ThreadPoolExecutor(2) as pool:
            writes = sorted(pool.map(lambda _: settle_once(), range(2)))
        assert writes == [False, True], writes
        version = wait_index(db, cache, exam)
        after = board(client, base, exam, 1)
        assert after["mine"]["score"] == before["mine"]["score"] + 2000
        db.execute(
            "UPDATE lab_workflow_evaluation SET status=status WHERE submitted_run_id=%s", (runs[0],)
        )
        assert wait_index(db, cache, exam) == version
        prefix = "exam:{" + exam + "}:rank2:"
        cache.delete(prefix + "scores")
        start = time.perf_counter()
        assert board(client, base, exam, 1) == after
        cardinality = db.execute(
            "SELECT count(*) FROM lab_exam_candidate WHERE exam_id=%s AND graded>0", (exam,)
        ).fetchone()[0]
        deadline = time.monotonic() + 30
        while cache.zcard(prefix + "scores") != cardinality:
            if time.monotonic() > deadline:
                raise TimeoutError("部分丢键后未完成重建")
            time.sleep(0.02)
        wait_index(db, cache, exam)
        check(db, cache, client, [exam], "ZSET", 3000)
        rebuild_ms = round(1000 * (time.perf_counter() - start))
        # 停顿只作用于本脚本已核对映射端口的验证容器。
        subprocess.run(["docker", "pause", container], capture_output=True, check=True)
        try:
            start = time.perf_counter()
            fallback = board(client, base, exam, 1)
            unavailable_ms = round(1000 * (time.perf_counter() - start))
            assert fallback == after
            assert settle(db, runs[1])
            assert (
                board(client, base, exam, 48)["mine"]["score"]
                == board(client, url(PORTS["DATABASE"]), exam, 48)["mine"]["score"]
            )
        finally:
            subprocess.run(["docker", "unpause", container], capture_output=True, check=True)
        assert wait_index(db, cache, exam) == version + 1
        check(db, cache, client, [exam], "ZSET", 3000)
        assert all(0 < cache.ttl(prefix + k) <= 604800 for k in ["version", "scores", "graded"])
        report = dict(
            people=3000,
            concurrent_settlements=writes,
            rebuild_ms=rebuild_ms,
            redis_pause_fallback_ms=unavailable_ms,
            rank_equal_after_recovery=True,
        )
        (workdir() / "fault-report.json").write_text(json.dumps(report))
        print(json.dumps(report))


if __name__ == "__main__":
    run()
