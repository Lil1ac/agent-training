"""隔离服务网络内的真实阻塞运行、交卷、教师查询和管理员审计重放。"""
import json
import sys
from concurrent.futures import ThreadPoolExecutor
from uuid import uuid4

import httpx
from fixture import OUTPUT, TASK, graph
from verify_run_chain import user_headers as headers

BASE = "http://lab-a:8084/api/lab"


def api(method, path, user, role="student", **kwargs):
    response = httpx.request(method, BASE + path, headers=headers(user, role), timeout=45, **kwargs)
    response.raise_for_status()
    data = response.json()
    assert data["code"] == 200, data.get("message")
    return data["data"]


def run(label):
    user = str(uuid4())
    body = dict(userId=user, taskId=TASK, requestId=str(uuid4()), graph=graph(), inputs={"probe_id": label})
    state = api("POST", "/experiment/execute", user, json=body)
    if label == "crash-0":
        api("POST", "/experiment/submit", user, params={"taskId": TASK})
    return dict(user=user, id=state["runId"], delivered=state["auditDelivered"], probe=label)


action, value = sys.argv[1:3]
if action == "run":
    with ThreadPoolExecutor(6) as pool:
        rows = list(pool.map(run, [f"{value}-{i}" for i in range(int(sys.argv[3]))]))
    (OUTPUT / (value + ".json")).write_text(json.dumps(rows))
elif action == "replay":
    assert api("POST", f"/admin/run-audits/{value}/replay", str(uuid4()), "admin") is True
elif action == "detail":
    data = api("GET", f"/submissions/{value}", str(uuid4()), "teacher")
    (OUTPUT / sys.argv[3]).write_text(json.dumps(data))
