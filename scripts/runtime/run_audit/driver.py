"""隔离服务网络内的真实阻塞运行、交卷、教师查询和管理员审计重放。"""
import base64
import hmac
import json
import sys
from concurrent.futures import ThreadPoolExecutor
from uuid import uuid4

import httpx
from fixture import OUTPUT, TASK, graph, lab_probe

BASE = "http://lab-a:8084/api/lab"


def headers(user, role="student"):
    result = lab_probe.user_headers(user)
    head, claims, _ = result["Authorization"][7:].split(".")
    payload = json.loads(base64.urlsafe_b64decode(claims + "==="))
    payload["role"] = role
    signed = head + "." + lab_probe._base64(json.dumps(payload).encode())
    secret = lab_probe._secret()
    sig = hmac.new(secret, signed.encode(), lab_probe._jwt_digest(secret)[1]).digest()
    result["Authorization"] = "Bearer " + signed + "." + lab_probe._base64(sig)
    return result


def api(method, path, user, role="student", **kwargs):
    response = httpx.request(method, BASE + path, headers=headers(user, role), timeout=45, **kwargs)
    response.raise_for_status()
    data = response.json()
    assert data["code"] == 200, data.get("message")
    return data["data"]


def run(label):
    user = str(uuid4())
    body = dict(userId=user, taskId=TASK, requestId=str(uuid4()), graph=graph(None), inputs={"probe_id": label})
    state = api("POST", "/experiment/execute", user, json=body)
    if label == "crash-0":
        api("POST", "/experiment/submit", user, params={"taskId": TASK})
    return dict(user=user, id=state["runId"], delivered=state["auditDelivered"], probe=label)


action, value = sys.argv[1:3]
if action == "run":
    with ThreadPoolExecutor(6) as pool:
        rows = list(pool.map(run, [f"{value}-{i}" for i in range(int(sys.argv[3]))]))
    lab_probe.write_json(OUTPUT / (value + ".json"), rows)
elif action == "replay":
    assert api("POST", f"/admin/run-audits/{value}/replay", str(uuid4()), "admin") is True
elif action == "detail":
    data = api("GET", f"/submissions/{value}", str(uuid4()), "teacher")
    lab_probe.write_json(OUTPUT / sys.argv[3], data)
