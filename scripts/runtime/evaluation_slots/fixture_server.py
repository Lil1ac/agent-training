"""隔离 Task、审计接收器与固定延时模型。判题、准入、执行及租约均走真实服务。"""
import json
import time
from urllib.request import Request, urlopen
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Lock, Thread
from uuid import NAMESPACE_URL, uuid5

from fixture import TASK, OUTPUT, graph, lab_probe

VERSION = str(uuid5(NAMESPACE_URL, TASK))
TASK_PATH = "/internal/tasks/" + TASK
CASES = [dict(name=f"case-{i}", inputs={"probe_id": f"hidden-{i}"}, checks=[
    dict(id="echo", label="echo", type="EQUALS", output="result", outputFormat="TEXT", expected=f"hidden-{i}")
]) for i in range(3)]
MODEL_LOG_LOCK = Lock()
PUBLISHED = dict(id=TASK, publishedVersionId=VERSION, name="evaluation", difyAppMode="workflow",
                 publishStatus="PUBLISHED", genericGradingEnabled=True, templateGraph={"graph": graph(None)},
                 standardStepProtocol={"steps": [dict(stepId="wire", index=0, title="wire", validators=[
                     dict(type="EDGE_EXISTS", sourceNodeId="start", targetNodeId="model")])]})


def hold(stage):
    flag = OUTPUT / ("hold-" + stage)
    if flag.exists():
        (OUTPUT / ("entered-" + stage)).touch()
        deadline = time.monotonic() + 30
        while flag.exists() and time.monotonic() < deadline:
            time.sleep(.05)


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def send_json(self, data):
        body = json.dumps(data).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if not lab_probe._valid_service_token(self.headers.get("Authorization", ""), lab_probe._secret()):
            return self.send_error(401)
        if self.path in (TASK_PATH, f"{TASK_PATH}/versions/{VERSION}"):
            data = PUBLISHED
        elif self.path == f"{TASK_PATH}/versions/{VERSION}/generic-grading":
            hold("prepare")
            cases = CASES
            # 夹具省略绑定的评分模型，模拟语义项无法自动评分。
            if (OUTPUT / "unavailable-judge").exists():
                cases = [dict(CASES[0], checks=[dict(id="logic", label="表达", type="SEMANTIC",
                          output="result", outputFormat="TEXT", criterion="内容完整", referenceText="答案")])]
            data = dict(schemaVersion=1, enabled=True, cases=cases)
        else:
            return self.send_error(404)
        self.send_json(dict(code=200, data=data))

    def do_POST(self):
        item = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        if self.path == "/model":
            # Windows 共享卷上并发 append 可能互相覆盖，调用次数必须可逐条对账。
            with MODEL_LOG_LOCK, (OUTPUT / "model.jsonl").open("a") as out:
                out.write(json.dumps(dict(at=time.time(), probe=item["probe"])) + "\n")
            if item["probe"].startswith("hidden-"):
                hold("execute")
            time.sleep(0.45)
            return self.send_json(item)
        if not lab_probe._valid_service_token(self.headers.get("Authorization", ""), lab_probe._secret()):
            return self.send_error(401)
        if self.path == "/internal/executions/save-trace":
            return self.send_json(dict(code=200, data={"id": item["id"]}))
        if self.path == "/internal/tasks/batch":
            return self.send_json(dict(code=200, data=[PUBLISHED] if TASK in item else []))
        return self.send_error(404)


if __name__ == "__main__":
    Thread(target=ThreadingHTTPServer(("0.0.0.0", 47192), Handler).serve_forever, daemon=True).start()
    ThreadingHTTPServer(("0.0.0.0", 47193), Handler).serve_forever()
