"""隔离故障注入点，只延迟 Execution 提交事务后的回执，不修改应用代码或数据库。"""
import http.client
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

OUT = Path("/results")


class Proxy(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def forward(self):
        if self.command == "POST" and self.path.endswith("/persisted") and (OUT / "hold").exists():
            (OUT / "held").write_text(self.path.split("/")[-2])
            for _ in range(200):
                if not (OUT / "hold").exists():
                    break
                time.sleep(.1)
            self.send_error(503)
            return
        if (OUT / "reject-read").exists() and self.command == "GET":
            self.send_error(503)
            return
        connection = http.client.HTTPConnection("lab-a", 8084, timeout=5)
        try:
            connection.request(self.command, self.path, headers={"Authorization": self.headers["Authorization"]})
            reply = connection.getresponse()
            data = reply.read()
            self.send_response(reply.status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
        finally:
            connection.close()

    do_GET = forward
    do_POST = forward


ThreadingHTTPServer(("0.0.0.0", 47194), Proxy).serve_forever()
