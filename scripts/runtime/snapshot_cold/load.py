"""在共享 Docker 网络中预建连接，共同放行后分别记录每个请求的发送及完成时刻。"""
import asyncio
import concurrent.futures
import hashlib
import json
import math
import multiprocessing
import socket
import sys
import time

import h11


def p95(values):
    return sorted(values)[math.ceil(.95 * len(values)) - 1]


async def burst(task, version, students, graph, first, barrier):
    ports = [(socket.gethostbyname(host), 8081) for host in ("task-a", "task-b")]
    pairs = []
    # 分批预连，减少 DNS、listen backlog 和打开文件等准备开销对放行时间的影响。
    for start in range(0, len(students), 32):
        part = range(start, min(start + 32, len(students)))
        pairs.extend(await asyncio.gather(*(asyncio.open_connection(*ports[(first + i) % 2]) for i in part)))
    protocols = [h11.Connection(h11.CLIENT) for _ in pairs]
    frames = []
    for i, proto in enumerate(protocols):
        headers = [(b"host", b"localhost"), (b"authorization", ("Bearer " + students[i]).encode())]
        frames.append(proto.send(h11.Request(method=b"GET", target=f"/api/task/{task}".encode(), headers=headers))
                      + proto.send(h11.EndOfMessage()))
    starts = []

    async def receive(i):
        reader, writer = pairs[i]
        proto = protocols[i]
        body = bytearray()
        status = None
        try:
            while True:
                event = proto.next_event()
                if event is h11.NEED_DATA:
                    chunk = await reader.read(65536)
                    proto.receive_data(chunk)
                elif isinstance(event, h11.Response):
                    status = event.status_code
                elif isinstance(event, h11.Data):
                    body.extend(event.data)
                elif isinstance(event, h11.EndOfMessage):
                    break
                elif isinstance(event, h11.ConnectionClosed):
                    raise RuntimeError("学生详情响应不完整")
            # 解析和校验在本轮所有响应完成后做，避免客户端的 JSON 解析干扰后续请求计时。
            return time.perf_counter_ns(), status, body
        finally:
            writer.close()

    # 全部连接准备好后统一放行，工作进程共用 Linux 单调时钟。
    if barrier is not None:
        barrier.wait(timeout=30)
    for i, (_, writer) in enumerate(pairs):
        starts.append(time.perf_counter_ns())
        writer.write(frames[i])
    responses = await asyncio.gather(*(asyncio.wait_for(receive(i), timeout=20) for i in range(len(pairs))),
                                     return_exceptions=True)
    # 所有分片都结束计时后再校验 JSON，防止一个进程先完成时抢占其他分片的 CPU。
    if barrier is not None:
        barrier.wait(timeout=30)
    hashes, finishes, failures = set(), [], []
    body_bytes = 0
    for i, response in enumerate(responses):
        if isinstance(response, BaseException):
            failures.append([first + i, type(response).__name__])
            finishes.append(None)
            continue
        finish, status, body = response
        if status != 200:
            failures.append([first + i, status])
            finishes.append(None)
            continue
        finishes.append(finish)
        dto = json.loads(body)["data"]
        assert dto["id"] == task and dto["publishedVersionId"] == version and dto["sortOrder"] == 17
        assert dto["templateGraph"]["graph"] == graph and dto.get("referenceGraph") is None
        assert dto.get("referenceGraphUpdatedAt") is None and b"teacher-only" not in body
        normalized = {k: v for k, v in dto.items() if k not in ("id", "publishedVersionId", "publishedAt", "createdAt", "updatedAt")}
        hashes.add(hashlib.sha256(json.dumps(normalized, sort_keys=True).encode()).hexdigest())
        body_bytes = len(body)
    return starts, finishes, failures, hashes, body_bytes


def run_shard(args, first, barrier):
    return asyncio.run(burst(**args, first=first, barrier=barrier))


def run(args):
    workers = args.pop("workers", 1)
    count = len(args["students"])
    if workers == 1:
        results = [run_shard(args, 0, None)]
    else:
        # 进程间只在发流前、收包后协调；IPC 和传回结果不进入 HTTP 耗时。
        ctx = multiprocessing.get_context("fork")
        with ctx.Manager() as manager, concurrent.futures.ProcessPoolExecutor(workers, mp_context=ctx) as pool:
            barrier = manager.Barrier(workers)
            futures = []
            for index in range(workers):
                start, end = count * index // workers, count * (index + 1) // workers
                shard = dict(args, students=args["students"][start:end])
                futures.append(pool.submit(run_shard, shard, start, barrier))
            results = [future.result() for future in futures]
    first_send = min(result[0][0] for result in results)
    offsets, timings, failures, hashes = [], [], [], set()
    for starts, finishes, errors, digests, size in results:
        offsets.extend(round((start - first_send) / 1e6, 3) for start in starts)
        timings.extend(round((end - start) / 1e6, 3) if end is not None else None
                       for start, end in zip(starts, finishes))
        failures.extend(errors)
        hashes.update(digests)
    assert len(hashes) <= 1
    valid = [value for value in timings if value is not None]
    return {"ms": timings, "p95_ms": p95(valid) if valid else None, "send_offset_ms": offsets,
            "send_spread_ms": max(offsets), "ok": len(valid), "errors": failures,
            "content_sha256": next(iter(hashes), None), "last_body_bytes": max(r[4] for r in results)}


if __name__ == "__main__":
    args = json.load(sys.stdin)
    print(json.dumps(run(args)))
