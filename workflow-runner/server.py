"""受信执行服务。默认只在回环接口监听，各服务使用各自的随机凭据。"""

import hmac
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
import re
import select
import socket
from threading import BoundedSemaphore

from execution import CODE_LIMIT, DOCUMENTS, FILE_LIMIT, LANGUAGES, Executor, JobError, payload


def settings(env):
    code, documents = env.get("RUNNER_CODE_TOKEN", ""), env.get("RUNNER_DOCUMENT_TOKEN", "")
    if code == documents or any(x and not re.fullmatch("[a-zA-Z0-9_-]{32,128}", x) for x in [code, documents]):
        raise ValueError("至少配置一种能力，各服务请分别使用 32 至 128 位随机令牌")
    runtime = env.get("RUNNER_RUNTIME", "")
    image = env.get("RUNNER_DOCUMENT_IMAGE", "")
    if runtime not in {"", "runsc"} or documents and not re.fullmatch("sha256:[a-f0-9]{64}", image):
        raise ValueError("容器运行时或文档镜像配置错误")
    instance = env.get("RUNNER_INSTANCE", "default")
    executor = Executor(instance, {"document": image}, runtime)
    return executor, code, documents


class Runner(ThreadingHTTPServer):
    """HTTP 连接和运行任务独立限流。长时间 OCR 不占用脚本的任务额度。"""

    daemon_threads = False
    request_queue_size = 16

    def __init__(self, port, executor, code, documents, slots=2, document_slots=1):
        self.executor = executor
        self.gate = BoundedSemaphore(24)
        self.jobs = {}
        script_gate = BoundedSemaphore(slots)
        doc_gate = BoundedSemaphore(document_slots)
        if code:
            for lang in LANGUAGES:
                self.jobs["/v1/code/" + lang] = (lang, code, script_gate, CODE_LIMIT, "application/json")
        if documents:
            for fmt in DOCUMENTS:
                self.jobs["/v1/documents/" + fmt] = (fmt, documents, doc_gate, FILE_LIMIT, "application/octet-stream")
        super().__init__(("127.0.0.1", port), Handler)

    def process_request(self, request, client_address):
        if not self.gate.acquire(blocking=False):
            self.shutdown_request(request)
            return
        request.settimeout(15)
        try:
            super().process_request(request, client_address)
        except BaseException:
            self.gate.release()
            raise

    def process_request_thread(self, request, client_address):
        try:
            super().process_request_thread(request, client_address)
        finally:
            self.gate.release()

    def handle_error(self, request, client_address):
        # 请求体、凭据、文档与用户输出不得写入日志。
        print("执行服务连接异常", flush=True)


class Handler(BaseHTTPRequestHandler):
    server_version = "TrainingRunner"
    sys_version = ""

    def log_message(self, *args):
        pass

    def send_error(self, code, message=None, explain=None):
        self.reply(code, {"error": "invalid_request"})

    def reply(self, status, obj):
        data = json.dumps(obj, separators=(",", ":"), ensure_ascii=False, allow_nan=False).encode("utf8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Connection", "close")
        self.end_headers()
        self.wfile.write(data)

    def disconnected(self):
        try:
            return bool(select.select([self.connection], [], [], 0)[0]) and not self.connection.recv(1, socket.MSG_PEEK)
        except OSError:
            return True

    def do_POST(self):
        route = self.server.jobs.get(self.path)
        if not route:
            return self.reply(404, {"error": "not_enabled"})
        kind, token, gate, limit, media = route
        auth = self.headers.get_all("Authorization", [])
        if len(auth) != 1 or not hmac.compare_digest(auth[0].encode(), b"Bearer " + token.encode()):
            return self.reply(401, {"error": "not_authorized"})
        sizes = self.headers.get_all("Content-Length", [])
        if (len(sizes) != 1 or not re.fullmatch("[1-9][0-9]{0,8}", sizes[0])
                or self.headers.get("Transfer-Encoding") or self.headers.get_content_type() != media):
            return self.reply(400, {"error": "invalid_request"})
        size = int(sizes[0])
        if size > limit:
            return self.reply(413, {"error": "input_limit"})
        if not gate.acquire(blocking=False):
            return self.reply(429, {"error": "capacity"})
        try:
            raw = self.rfile.read(size)
            if len(raw) != size:
                raise JobError("invalid_request")
            result = self.server.executor.run(kind, payload(kind, raw), self.disconnected)
            # 受信层包裹响应，脚本返回的字段无法伪装为服务端错误。
            self.reply(200, {"result": result})
        except JobError as error:
            if error.reason == "disconnected":
                return
            if error.reason == "cleanup_uncertain":
                status = 502
            elif error.reason in ("executor_unavailable", "not_enabled"):
                status = 503
            else:
                status = 422
            detail = {"error": error.reason}
            if error.line is not None:
                detail["line"] = error.line
            self.reply(status, detail)
        except OSError:
            self.close_connection = True
        finally:
            gate.release()


def main():
    code_slots, document_slots = (int(os.environ.get(key, default)) for key, default in
                                  (("RUNNER_CODE_SLOTS", 2), ("RUNNER_DOCUMENT_SLOTS", 1)))
    if not (1 <= code_slots <= 16 and 1 <= document_slots <= 4):
        raise ValueError("并发数超出范围")
    with Runner(int(os.environ.get("RUNNER_PORT", "8091")), *settings(os.environ), code_slots, document_slots) as runner:
        runner.executor.recover()
        print("执行服务已在回环端口 %d 就绪" % runner.server_port, flush=True)
        try:
            runner.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
