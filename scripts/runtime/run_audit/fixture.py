"""向隔离的 Lab 提供测试任务，记录 Dify 实际发出的每次 HTTP 模型请求。"""
import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Lock, Thread
from types import SimpleNamespace

import lab_probe

OUTPUT = Path("/results")
TASK = os.environ["PROBE_TASK"]
LOCK = Lock()


def graph(_):
    graph = lab_probe_graph("http://unused/model")
    model = graph["nodes"][1]
    model.update(type="llm", data={
        "type": "llm", "title": "模拟模型", "model": {"mode": "chat", "provider": "fixture",
        "name": "audit-mock", "completion_params": {}}, "context": {"enabled": False, "variable_selector": []},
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
        with LOCK, (OUTPUT / "calls.jsonl").open("a", encoding="utf-8") as stream:
            stream.write(json.dumps(item) + "\n")
        self.send_response(200)
        self.end_headers()
        self.wfile.write(json.dumps(item).encode())


if __name__ == "__main__":
    options = SimpleNamespace(task_id=TASK, model_url="", output=OUTPUT, bind="0.0.0.0", port=47193)
    Thread(target=lab_probe.serve, args=(options,), daemon=True).start()
    ThreadingHTTPServer(("0.0.0.0", 47192), Provider).serve_forever()
