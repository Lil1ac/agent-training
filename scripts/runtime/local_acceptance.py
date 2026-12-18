"""现有本地环境的非破坏验收：专用学生、专用任务，不修改原教学记录。"""
import json
import os
from pathlib import Path
import secrets
import sys
import time
from uuid import uuid4

import httpx
from local_deployment import CACHE, sql
from verify_run_chain import graph

STATE = CACHE / "acceptance.private.json"
RESULT = CACHE / "acceptance-result.json"
BASE = "http://127.0.0.1:5173/agent/api"


def api(client, method, path, **kwargs):
    response = client.request(method, BASE + path, **kwargs)
    response.raise_for_status()
    result = response.json()
    assert result.get("code") == 200, {"path": path, "code": result.get("code"), "message": result.get("message")}
    return result.get("data")


def prepare():
    assert not STATE.exists(), "Fixture already exists; reuse it instead of creating duplicates"
    teacher_token = os.environ.get("AGENT_ACCEPTANCE_TEACHER_TOKEN")
    assert teacher_token, "Set AGENT_ACCEPTANCE_TEACHER_TOKEN to a teacher/admin access token before preparing fixtures"
    teacher_headers = {"Authorization": "Bearer " + teacher_token}
    state = {"username": "runtime_verify_" + uuid4().hex[:8], "password": secrets.token_urlsafe(18),
             "task_id": str(uuid4())}
    with httpx.Client(timeout=45, trust_env=False) as client:
        user = api(client, "POST", "/users/register", json={k: state[k] for k in ("username", "password")})
        state["user_id"] = user["id"]
        # 先保存可恢复状态，后续步骤失败时也不会遗留无法定位的账号。
        STATE.write_text(json.dumps(state, indent=2), encoding="utf-8")
        task_graph = graph(10)
        for i, node in enumerate(task_graph["nodes"]):
            node["position"] = {"x": 80 + i * 320, "y": 180}
        task_graph["nodes"][0]["data"]["title"] = "验收输入"
        task_graph["nodes"][1]["data"]["title"] = "等待 10 秒（停止验收）"
        task_graph["nodes"][2]["data"]["title"] = "验收输出"
        task_graph["nodes"][0]["data"]["variables"][0]["default"] = "local-runtime-proof"
        # 走真实发布入口，不能用直接修改 publish_status 绕过任务快照。
        task = api(client, "POST", "/task/manage/from-graph", headers=teacher_headers,
                   json={"name": "[验收] 本地运行与停止", "mode": "workflow", "graph": task_graph})
        state["task_id"] = task["id"]
        STATE.write_text(json.dumps(state, indent=2), encoding="utf-8")
        api(client, "POST", f"/task/manage/{task['id']}/publish", headers=teacher_headers)
        state["graph"] = task_graph
        STATE.write_text(json.dumps(state, indent=2), encoding="utf-8")
    print(json.dumps({k: state[k] for k in ("username", "user_id", "task_id")}, indent=2))


def verify():
    state = json.loads(STATE.read_text(encoding="utf-8"))
    with httpx.Client(timeout=45, trust_env=False) as client:
        login = api(client, "POST", "/users/login", json={k: state[k] for k in ("username", "password")})
        client.headers["Authorization"] = "Bearer " + login["token"]
        body = {"userId": state["user_id"], "taskId": state["task_id"], "graphData": state["graph"]}
        api(client, "POST", "/lab/experiment/workflow", json=body)
        results = {"base_url": BASE, "task_id": state["task_id"], "cases": []}

        def run(request, stop=False):
            start = time.perf_counter()
            events = []
            stop_receipt = None
            with client.stream("POST", BASE + "/lab/experiment/execute/stream", json=request) as response:
                response.raise_for_status()
                for line in response.iter_lines():
                    if not line.startswith("data:"):
                        continue
                    event = json.loads(line[5:])
                    events.append(event)
                    if stop and event.get("event") == "node_started" and event.get("data", {}).get("node_id") == "hold":
                        run_id = events[0]["data"]["runId"]
                        stop_receipt = api(client, "POST", f"/lab/experiment/runs/{run_id}/stop")
            return events, stop_receipt, round((time.perf_counter() - start) * 1000, 2)

        for stopping in (False, True):
            request = {"requestId": str(uuid4()), "taskId": state["task_id"],
                       "graph": state["graph"], "inputs": {"text": "local-runtime-proof"}}
            events, receipt, elapsed = run(request, stopping)
            assert events[0]["event"] == "run_receipt", events
            run_id = events[0]["data"]["runId"]
            assert events[-1]["event"] == "workflow_finished", events
            expected = "STOPPED" if stopping else "SUCCEEDED"
            deadline = time.monotonic() + 20
            while True:
                row = json.loads(sql(f"SELECT row_to_json(r) FROM (SELECT status,audit_delivered_at,audit_attempts FROM lab_workflow_run WHERE id='{run_id}') r"))
                if row["audit_delivered_at"]:
                    break
                assert time.monotonic() < deadline, row
                time.sleep(.2)
            assert row["status"] == expected, row
            trace = api(client, "GET", f"/execution-trace/{run_id}")
            assert trace["id"] == run_id
            count = int(sql(f"SELECT count(*) FROM execution_trace WHERE id='{run_id}'"))
            assert count == 1
            item = {"case": "stop" if stopping else "success", "run_id": run_id,
                    "status": row["status"], "elapsed_ms": elapsed, "audit_attempts": row["audit_attempts"],
                    "trace_count": count, "stop_receipt": receipt,
                    "snapshot_count": int(sql(f"SELECT count(*) FROM execution_snapshot WHERE execution_trace_id='{run_id}'"))}
            if not stopping:
                replay, _, _ = run(request)
                assert [e["event"] for e in replay] == ["run_receipt", "workflow_finished"]
                item["duplicate_replayed_without_execution"] = True
            results["cases"].append(item)
            RESULT.write_text(json.dumps(results, indent=2), encoding="utf-8")
            print(json.dumps(item, ensure_ascii=True), flush=True)


if __name__ == "__main__":
    {"prepare": prepare, "verify": verify}[sys.argv[1]]()
