"""复用隔离任务和资源服务，为评测补充固定用例和可控阻塞点。"""

import json
import time
from http.server import ThreadingHTTPServer

from fixture import Handler, LOCK, OUTPUT, PUBLISHED, TASK_PATH, VERSION

CASES = [dict(name=f"case-{i}", inputs={"probe_id": f"hidden-{i}"}, checks=[
    dict(id="echo", label="echo", type="EQUALS", output="result", outputFormat="TEXT", expected=f"hidden-{i}")
]) for i in range(3)]
PUBLISHED.update(name="evaluation", genericGradingEnabled=True,
                 standardStepProtocol={"steps": [dict(stepId="wire", index=0, title="wire", validators=[
                     dict(type="EDGE_EXISTS", sourceNodeId="start", targetNodeId="model")])]})


def hold(stage):
    flag = OUTPUT / ("hold-" + stage)
    if flag.exists():
        (OUTPUT / ("entered-" + stage)).touch()
        deadline = time.monotonic() + 30
        while flag.exists() and time.monotonic() < deadline:
            time.sleep(.05)


class EvaluationHandler(Handler):
    def extra(self):
        if self.path != f"{TASK_PATH}/versions/{VERSION}/generic-grading":
            return self.send_error(404)
        hold("prepare")
        cases = CASES
        # 不指定评分模型，模拟语义判题无法完成的通知场景。
        if (OUTPUT / "unavailable-judge").exists():
            cases = [dict(CASES[0], checks=[dict(id="logic", label="表达", type="SEMANTIC",
                     output="result", outputFormat="TEXT", criterion="内容完整", referenceText="答案")])]
        self.respond(dict(schemaVersion=1, enabled=True, cases=cases))

    def record(self, label):
        with LOCK, (OUTPUT / "model.jsonl").open("a") as log:
            log.write(json.dumps(dict(at=time.time(), probe=label)) + "\n")
        if label.startswith("hidden-"):
            hold("execute")
        time.sleep(0.45)


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 47193), EvaluationHandler).serve_forever()
