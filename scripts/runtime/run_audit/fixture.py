"""测试用 Task、模型目录与模型调用端点。图编译、运行、排队和审计仍由真实服务执行。"""

import base64
import hashlib
import hmac
import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Lock
import time
from urllib.parse import urlsplit
from uuid import NAMESPACE_URL, uuid5

OUTPUT = Path("/results")
TASK = os.environ["PROBE_TASK"]
VERSION = str(uuid5(NAMESPACE_URL, TASK))
TASK_PATH = "/internal/tasks/" + TASK
MODEL = dict(id=str(uuid5(NAMESPACE_URL, TASK + "/model")), type="llm", provider="platform",
             model="audit-mock", revision=1)
LOCK = Lock()


def graph():
    return {"flowVersion": "training.flow/1", "nodes": [
        {"id": "start", "data": {"type": "start", "title": "开始", "variables": [
            {"variable": "probe_id", "type": "text-input", "required": True, "label": "请求标记"}]}},
        {"id": "model", "data": {"type": "llm", "title": "模拟模型",
            "model": {"mode": "chat", "provider": MODEL["provider"], "name": MODEL["model"], "completion_params": {}},
            "prompt_template": [{"role": "user", "text": "{{#start.probe_id#}}"}]}},
        {"id": "end", "data": {"type": "end", "title": "结束", "outputs": [
            {"variable": "result", "value_selector": ["model", "text"]}]}}],
        "edges": [{"id": "first", "source": "start", "target": "model"},
                  {"id": "last", "source": "model", "target": "end"}]}


PUBLISHED = dict(id=TASK, publishedVersionId=VERSION, name="audit", workflowMode="workflow",
                 publishStatus="PUBLISHED", templateGraph={"graph": graph()})


def internal(authorization):
    # 测试客户端和 Lab 共用每次运行随机生成的 64 字节签名密钥。
    if not authorization.startswith("Bearer "):
        return False
    try:
        header, payload, signature = authorization[7:].split(".")
        digest = hmac.new(os.environ["JWT_SECRET"].encode(), (header + "." + payload).encode(), hashlib.sha512)
        if not hmac.compare_digest(base64.urlsafe_b64encode(digest.digest()).rstrip(b"="), signature.encode()):
            return False
        metadata, claims = [json.loads(base64.urlsafe_b64decode(part + "===")) for part in (header, payload)]
        return (metadata["alg"] == "HS512" and claims["sub"] == "agent-service-lab" and
                claims["type"] == "service" and claims["scope"] == "agent-training-internal" and claims["exp"] > time.time())
    except (KeyError, TypeError, ValueError):
        return False


class Handler(BaseHTTPRequestHandler):
    published = PUBLISHED

    def log_message(self, *_):
        pass

    def respond(self, value):
        body = json.dumps(dict(code=200, data=value)).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if not internal(self.headers.get("Authorization", "")):
            return self.send_error(401)
        if self.path in (TASK_PATH, f"{TASK_PATH}/versions/{VERSION}"):
            return self.respond(self.published)
        if urlsplit(self.path).path == "/internal/models/llm/by-name":
            return self.respond(MODEL)
        return self.extra()

    def extra(self):
        self.send_error(404)

    def record(self, label):
        with LOCK, (OUTPUT / "calls.jsonl").open("a", encoding="utf-8") as stream:
            stream.write(json.dumps(dict(probe=label)) + "\n")

    def do_POST(self):
        if not internal(self.headers.get("Authorization", "")):
            return self.send_error(401)
        item = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        if self.path == "/internal/tasks/batch":
            return self.respond([self.published] if TASK in item else [])
        if self.path == "/internal/workflow/nodes/complete":
            label = item["messages"][-1]["content"]
            self.record(label)
            return self.respond(dict(state="OK", value=dict(text=label, inputTokens=1, outputTokens=1)))
        if self.path == "/internal/executions/save-trace":
            return self.respond(dict(id=item["id"]))
        self.send_error(404)


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 47193), Handler).serve_forever()
