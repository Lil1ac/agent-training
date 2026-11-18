"""仅监听回环地址的故障代理；用于真实引擎已受理、Lab 尚未收到 SSE 的窗口。"""

import argparse
import json
import socket
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import httpx


class Proxy(ThreadingHTTPServer):
    daemon_threads = True
    request_queue_size = 128

    def __init__(self, port, upstream):
        super().__init__(('127.0.0.1', port), Handler)
        self.upstream = upstream
        self.client = httpx.Client(timeout=240, trust_env=False)
        self.lock = threading.Lock()
        self.next_fault = None
        self.evidence = []


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def do_GET(self):
        self.do_POST()

    def do_POST(self):
        body = self.rfile.read(int(self.headers.get('Content-Length', '0')))
        if self.path == '/_fault':
            with self.server.lock:
                if self.command == 'POST':
                    self.server.next_fault = json.loads(body)['mode']
                payload = json.dumps(self.server.evidence).encode()
            self.send_response(200)
            self.send_header('Content-Type', 'application/json')
            self.end_headers()
            self.wfile.write(payload)
            return
        fault = None
        if self.path.endswith('/runs/stream'):
            with self.server.lock:
                fault, self.server.next_fault = self.server.next_fault, None
        headers = {k: v for k, v in self.headers.items() if k.lower() not in {'host', 'content-length', 'connection'}}
        try:
            with self.server.client.stream(self.command, self.server.upstream+self.path, content=body, headers=headers) as upstream:
                chunks = iter(upstream.iter_raw())
                if fault:
                    first = next(chunks)
                    with self.server.lock:
                        self.server.evidence.append({'mode': fault, 'run_id': json.loads(body)['run_id'],
                                                     'upstream_received_bytes': len(first), 'forwarded_bytes_before_fault': 0})
                    if fault == 'drop-before-first':
                        # 上游已真实产生 SSE，但不给 Lab 转发响应头或数据。
                        self.connection.shutdown(socket.SHUT_RDWR)
                        self.connection.close()
                        return
                    if fault == 'delay-first':
                        time.sleep(1)
                self.send_response(upstream.status_code)
                self.send_header('Content-Type', upstream.headers.get('Content-Type', 'application/json'))
                self.end_headers()
                if fault:
                    self.wfile.write(first)
                    self.wfile.flush()
                for chunk in chunks:
                    self.wfile.write(chunk)
                    self.wfile.flush()
        except (BrokenPipeError, ConnectionResetError):
            # 关闭对应上游流，故障范围限制为本连接。
            pass


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--port', type=int, default=15002)
    parser.add_argument('--upstream', default='http://127.0.0.1:15001')
    args = parser.parse_args()
    Proxy(args.port, args.upstream).serve_forever()
