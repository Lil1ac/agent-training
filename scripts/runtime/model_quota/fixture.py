"""测试端只记录实际 HTTP 模型调用。模型额度独立计数，不读 Lab 的 Redis 或数据库。"""
import json
import os
import sys
import time
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Barrier, Lock, Thread
from types import SimpleNamespace
from uuid import uuid4

import lab_probe
from complex_graphs import scenario

OUTPUT = Path("/results")
TASK = os.environ["PROBE_TASK"]
COUNTS = Counter()
ATTEMPTS = Counter()
LOCK = Lock()


def graph(_):
    graph = lab_probe_graph("http://unused/model")
    model = graph["nodes"][1]
    model.update(type="llm", data={
        "type": "llm", "title": "模拟模型", "model": {"mode": "chat", "provider": "fixture",
        "name": "quota-mock", "completion_params": {}}, "context": {"enabled": False, "variable_selector": []},
        "vision": {"enabled": False}, "prompt_template": [{"role": "user", "text": "{{#start.probe_id#}}"}]})
    graph["nodes"][2]["data"]["outputs"] = [{"variable": "result", "value_selector": ["model", "text"]}]
    graph["edges"][0]["data"]["targetType"] = graph["edges"][1]["data"]["sourceType"] = "llm"
    return graph


lab_probe_graph = lab_probe.graph
lab_probe.graph = graph


class Provider(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def do_POST(self):
        if self.path != "/model":
            return self.send_error(404)
        item = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        with LOCK:
            window = int(time.time()) // 4
            status = 200 if COUNTS[window] < int(os.environ.get("PROBE_MODEL_REQUESTS", "2")) else 429
            COUNTS[window] += status == 200
            ATTEMPTS[item["probe"]] += 1
            if item["probe"].startswith("retry-") and ATTEMPTS[item["probe"]] == 1 and status == 200:
                status = 503  # 已经到达供应商的失败尝试也占用本窗口额度。
            with (OUTPUT / "calls.jsonl").open("a") as stream:
                stream.write(json.dumps(dict(item, window=window, status=status)) + "\n")
        self.send_response(status)
        self.end_headers()
        self.wfile.write(json.dumps(item).encode())


def batch(label, count, complex_graph=False):
    path = OUTPUT / label
    path.mkdir()
    barrier = Barrier(count)
    source = scenario(graph(None), label) if complex_graph else graph(None)
    body = [dict(userId=str(uuid4()), taskId=TASK, requestId=str(uuid4()), graph=source,
                 inputs={"probe_id": f"{label}-{i}"}) for i in range(count)]
    # 固定在窗口开始后不久提交，两轮给冷启动和边界抖动相同的余量。
    time.sleep(4 - time.time() % 4 + 0.15)
    with ThreadPoolExecutor(count) as pool:
        jobs = [pool.submit(lab_probe.run_request, f"http://lab-{'ab'[i % 2]}:8084", b, path, "", barrier)
                for i, b in enumerate(body)]
        results = [job.result() for job in jobs]
    lab_probe.write_json(path / "requests.json", body)
    lab_probe.write_json(path / "results.json", results)
    if not all(len(r["run_ids"]) == 1 for r in results):
        raise RuntimeError(f"受理失败，请检查 {path}/results.json")
    calls = OUTPUT / "calls.jsonl"
    before = calls.read_bytes() if calls.exists() else b""
    # 同一 requestId 经另一个 Lab 回放，逐条比对运行号。429 失败也应保留终态。
    for i, original in enumerate(body):
        replay = lab_probe.run_request(f"http://lab-{'ba'[i % 2]}:8084", original, path, ".replay")
        assert replay["run_ids"] == results[i]["run_ids"], replay
    assert calls.exists() and calls.read_bytes() == before, "回放改变了实际模型调用记录，或模型未被调用"


def cancel_waiting():
    import httpx
    user = str(uuid4())
    body = dict(userId=user, taskId=TASK, requestId=str(uuid4()), graph=graph(None), inputs={"probe_id": "cancelled"})
    headers = lab_probe.user_headers(user)
    with httpx.Client(timeout=20, trust_env=False) as client, client.stream("POST",
            "http://lab-a:8084/api/lab/experiment/execute/stream", json=body, headers=headers) as response:
        response.raise_for_status()
        for line in response.iter_lines():
            if not line.startswith("data:"):
                continue
            event = json.loads(line[5:])
            if event.get("event") == "run_receipt" and event["data"]["status"] == "QUEUED":
                run = event["data"]["runId"]
                reply = client.post(f"http://lab-b:8084/api/lab/experiment/runs/{run}/stop",
                                    params={"userId": user}, headers=headers)
                reply.raise_for_status()
                lab_probe.write_json(OUTPUT / "cancelled.json", {"runId": run})
                return
    raise AssertionError("没有观察到 Redis 超时后的原单延期")


def cancel_active():
    import httpx
    user = str(uuid4())
    headers = lab_probe.user_headers(user)
    body = dict(userId=user, taskId=TASK, requestId=str(uuid4()), graph=scenario(graph(None), "cancel-active"),
                inputs={"probe_id": "cancel-active"})
    time.sleep(4 - time.time() % 4 + 0.15)
    run = None
    stopped = False
    with httpx.Client(timeout=40, trust_env=False) as client, client.stream("POST",
            "http://lab-a:8084/api/lab/experiment/execute/stream", json=body, headers=headers) as response:
        response.raise_for_status()
        for line in response.iter_lines():
            if not line.startswith("data:"):
                continue
            event = json.loads(line[5:])
            data = event.get("data") or {}
            if event.get("event") == "run_receipt":
                run = data["runId"]
            if not stopped and event.get("event") == "node_started" and data["node_id"] == "third":
                reply = client.post(f"http://lab-b:8084/api/lab/experiment/runs/{run}/stop",
                                    params={"userId": user}, headers=headers)
                reply.raise_for_status()
                stopped = True
    assert run and stopped
    lab_probe.write_json(OUTPUT / "cancel-active.json", {"run": run})


def chatflow():
    import httpx
    source = scenario(graph(None), "sequence")
    answer = next(n for n in source["nodes"] if n["id"] == "end")
    answer.update(type="answer", data={"type": "answer", "title": "回复", "answer": "{{#fourth.text#}}"})
    run = str(uuid4())
    snapshot = dict(run_id=run, task_id=TASK, user=str(uuid4()), mode="advanced-chat", query="quota chat",
                    graph=source, inputs={"probe_id": "chat"}, model_quota=dict(provider="fixture", model="quota-mock",
                    max_requests=2, max_tokens=200, estimated_tokens=100, window_ms=4000, timeout_seconds=40))
    with httpx.Client(timeout=45, trust_env=False) as client:
        reply = client.post("http://engine-b:5001/internal/agent-training/v1/engine/runs/quota-v1/stream",
                            headers={"Authorization": "Bearer " + os.environ["JWT_SECRET"]}, json=snapshot)
        reply.raise_for_status()
    events = [json.loads(line[5:]) for line in reply.text.splitlines() if line.startswith("data:")]
    final, = [e["data"] for e in events if e["event"] == "workflow_finished"]
    assert final["status"] == "succeeded" and final["outputs"]["answer"] == "chat:fourth", events[-2:]
    lab_probe.write_json(OUTPUT / "chat.json", {"run": run, "status": final["status"]})


if __name__ == "__main__":
    if sys.argv[1] == "serve":
        Thread(target=lab_probe.serve, args=(SimpleNamespace(task_id=TASK, model_url="", output=OUTPUT,
               bind="0.0.0.0", port=47193),), daemon=True).start()
        ThreadingHTTPServer(("0.0.0.0", 47192), Provider).serve_forever()
    elif sys.argv[1] == "cancel":
        cancel_waiting()
    elif sys.argv[1] == "complex":
        batch(sys.argv[2], int(sys.argv[3]), complex_graph=True)
    elif sys.argv[1] == "cancel-active":
        cancel_active()
    elif sys.argv[1] == "chat":
        chatflow()
    else:
        batch(sys.argv[1], int(sys.argv[2]))
