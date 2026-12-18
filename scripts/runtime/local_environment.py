"""在隔离发布包上运行网关、队列与审计回归，退出时回收全部测试进程和容器。"""

import argparse
from contextlib import contextmanager
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import secrets
import subprocess
import sys
from tempfile import TemporaryDirectory
from threading import Thread
import time

from release_classroom_platform import ROOT, classroom_platform, snapshot_packages
from verify_release_smoke import production_env, require


class Fixture(BaseHTTPRequestHandler):
    """仅回显合成输入，让并发、停止和断线测试无需外部接口或付费请求。"""

    def log_message(self, *args):
        pass

    def do_POST(self):
        size = int(self.headers.get("Content-Length", "0"))
        if not 0 < size <= 65536:
            self.send_error(400)
            return
        request = json.loads(self.rfile.read(size))
        if self.path == "/delay":
            time.sleep(min(10, max(0, float(request["seconds"]))))
            result = request["text"].encode()
            mime = "text/plain; charset=utf-8"
        elif self.path == "/v1/chat/completions":
            prompt = request["messages"][-1]["content"]
            time.sleep(0.5 if "twelve" in prompt else 0.1)
            result = json.dumps({"choices": [{"message": {"role": "assistant", "content": "已完成练习"}}],
                                 "usage": {"prompt_tokens": 10, "completion_tokens": 4, "total_tokens": 14}}).encode()
            mime = "application/json"
        else:
            self.send_error(404)
            return
        self.send_response(200)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(result)))
        self.end_headers()
        try:
            self.wfile.write(result)
        except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
            # 停止正在等待 HTTP 的运行时，Lab 会先取消请求。
            pass


@contextmanager
def fixture():
    with ThreadingHTTPServer(("127.0.0.1", 0), Fixture) as server:
        thread = Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            yield f"http://127.0.0.1:{server.server_port}"
        finally:
            server.shutdown()
            thread.join()


class RunProbe:
    def __init__(self, endpoint, queued, output):
        self.endpoint = endpoint
        self.queued = queued
        self.output = output

    def bind(self, urls, jwt, database):
        self.urls = urls
        # 只传递本轮的随机凭据，不落盘，也不继承本机数据库或真实模型配置。
        self.env = {**production_env(jwt), "AGENT_VERIFICATION_CACHE": str(self.output),
                    "AGENT_VERIFICATION_URLS": json.dumps(urls), "AGENT_VERIFICATION_DB": database}

    def configure(self, config):
        properties = json.loads(config["SPRING_APPLICATION_JSON"])
        properties["workflow"] = {"http": {"endpoints": {"delay": {
            "method": "POST", "url": self.endpoint + "/delay",
            "parameters": ["text", "seconds"], "timeout-seconds": 15,
        }}}}
        config.update(SPRING_APPLICATION_JSON=json.dumps(properties), WORKFLOW_RUN_QUEUE_ENABLED=str(self.queued).lower(),
                      WORKFLOW_RUN_QUEUE_MAX_ACTIVE="4", WORKFLOW_RUN_QUEUE_MAX_WAITING="32")

    def run(self, case):
        mode = "queued" if self.queued else "direct"
        output = ["--output", str(self.output / (case + ".json"))]
        commands = {
            "chain": ["run_chain", *output],
            "queue": ["run_queue", "--mode", mode, "--functional-only", *output],
            "load": ["run_queue", "--mode", mode, *output],
            "metrics": ["run_observability", *output],
            "access": ["access_and_persistence"],
            "authoring": ["training_task_config"],
            "publication": ["task_publication"],
            "architecture": ["architecture_refinement"],
        }
        name, *args = commands[case]
        print("验收", case, flush=True)
        subprocess.run([sys.executable, "-B", "-X", "utf8", str(Path(__file__).with_name("verify_" + name + ".py")),
                        *args], env=self.env, cwd=ROOT, check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cases", nargs="+", choices=("chain", "queue", "load", "access", "architecture",
                                                     "publication", "authoring", "metrics"))
    parser.add_argument("--direct", action="store_true", help="不经过等待队列")
    parser.add_argument("--backend", type=Path, default=ROOT / "agent-training-backend")
    args = parser.parse_args()
    require(not args.direct or not {"queue", "metrics"}.intersection(args.cases), "队列和指标验收需要开启排队")
    output = ROOT / ".cache" / ("workflow-verification-" + secrets.token_hex(6))
    output.mkdir(parents=True)
    print("验收报告目录", output, flush=True)
    with TemporaryDirectory(dir=output) as directory, fixture() as endpoint:
        jars, _ = snapshot_packages(args.backend, Path(directory))
        probe = RunProbe(endpoint, not args.direct, output)
        with classroom_platform(jars, model_url=endpoint, probe=probe):
            failures = []
            for case in args.cases:
                try:
                    probe.run(case)
                except subprocess.CalledProcessError:
                    failures.append(case)
            require(not failures, "验收失败 " + ", ".join(failures))


if __name__ == "__main__":
    main()
