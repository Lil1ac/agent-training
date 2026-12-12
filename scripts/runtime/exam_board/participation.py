"""经真实网关压测公开测试的首次参加与重复请求，并逐个账号核对返回的编号。"""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
import os
import time
import uuid

import httpx

from bench import percentile, user_headers
from environment import PORTS, connect, state, url, workdir


def run(people, duplicates, workers):
    if not (0 <= duplicates <= people and people > 0 and workers > 0):
        raise ValueError("需要有效的账号数、重复提交数和并发数")
    os.environ["JWT_SECRET"] = state()["secret"]
    fixture = json.loads((workdir() / "verified-fixture.json").read_text(encoding="utf8"))
    api = url(PORTS["gateway"]) + "/agent/api"
    with connect() as db, httpx.Client(
        trust_env=False,
        timeout=20,
        limits=httpx.Limits(max_connections=workers, max_keepalive_connections=workers),
    ) as client:
        publication = client.post(
            api + "/task/tests",
            headers=user_headers(fixture["teacher"], "teacher"),
            json={"title": "公开测试并发参加验收", "questions": [{"taskId": fixture["task"], "maxPoints": 30}]},
        )
        publication.raise_for_status()
        result = publication.json()
        assert result["code"] == 200, result
        test = uuid.UUID(result["data"])
        accounts = [uuid.uuid5(test, str(i)) for i in range(people)]
        # 预置已注册的学习账号。发布测试时没有参与名单，冷启动安装也计入第一批请求。
        with db.cursor() as cursor:
            cursor.executemany(
                "INSERT INTO users(id,username,role) VALUES(%s,%s,'student')",
                [(u, "pt_" + u.hex) for u in accounts],
            )
        headers = [user_headers(str(u)) for u in accounts]
        order = [i for i in range(people) for _ in range(2 if i < duplicates else 1)]

        def join(index):
            start = time.monotonic()
            try:
                response = client.post(f"{api}/lab/tests/{test}/join", headers=headers[index])
                body = response.json()
                seat = body.get("data")
                ok = (
                    response.status_code == 200
                    and body.get("code") == 200
                    and isinstance(seat, int)
                    and seat > 0
                )
            except (httpx.HTTPError, ValueError):
                ok, seat = False, None
            return index, seat if ok else None, (time.monotonic() - start) * 1000

        start = time.monotonic()
        with ThreadPoolExecutor(max_workers=workers) as executor:
            responses = list(executor.map(join, order))
        elapsed = time.monotonic() - start
        members = dict(
            db.execute(
                "SELECT student_id,seat FROM lab_exam_candidate WHERE exam_id=%s", (test,)
            ).fetchall()
        )
        mismatches = sum(
            1 for i, seat, _ in responses if seat is None or members.get(accounts[i]) != seat
        )
        times = [ms for _, _, ms in responses]
        measured = dict(
            people=people,
            duplicate_requests=duplicates,
            workers=workers,
            requests=len(order),
            successful=sum(1 for _, seat, _ in responses if seat is not None),
            stored=len(members),
            unique_numbers=len(set(members.values())),
            mismatched_responses=mismatches,
            seconds=round(elapsed, 3),
            requests_per_second=round(len(order) / elapsed, 2),
            p50_ms=percentile(times, 0.5),
            p95_ms=percentile(times, 0.95),
            p99_ms=percentile(times, 0.99),
        )
        # 同一个新参与者同时命中三个 Lab JVM，跨实例也只能返回一个编号。
        owner = fixture["teacher"]
        scoped = user_headers(owner, "teacher")
        modes = ["DATABASE", "TOP_CACHE", "ZSET"] * 10

        def join_instance(mode):
            response = client.post(url(PORTS[mode]) + f"/api/lab/tests/{test}/join", headers=scoped)
            response.raise_for_status()
            body = response.json()
            assert body["code"] == 200, body
            return body["data"]

        with ThreadPoolExecutor(max_workers=30) as pool:
            returned = list(pool.map(join_instance, modes))
        stored = db.execute(
            "SELECT seat FROM lab_exam_candidate WHERE exam_id=%s AND student_id=%s", (test, owner)
        ).fetchall()
        assert len(stored) == 1 and set(returned) == {stored[0][0]}
        measured["cross_instance_duplicate_requests"] = len(returned)
        measured["cross_instance_numbers"] = len(set(returned))
        print(json.dumps(measured, ensure_ascii=False))
        (workdir() / "participation.json").write_text(json.dumps(measured, indent=2), encoding="utf8")
        assert len(members) == people == len(set(members.values())) and mismatches == 0, measured


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--people", type=int, default=3000)
    parser.add_argument("--duplicates", type=int, default=1000)
    parser.add_argument("--workers", type=int, default=64)
    args = parser.parse_args()
    run(args.people, args.duplicates, args.workers)
