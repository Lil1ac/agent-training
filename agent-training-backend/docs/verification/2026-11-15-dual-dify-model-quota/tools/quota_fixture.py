"""Shared model and pre-dispatch quota fixture for two disposable Dify instances."""

import argparse
from collections import Counter
from contextlib import nullcontext
from datetime import datetime, timezone
import http.client
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import re
from threading import Lock
import time
from urllib.parse import urlsplit
from uuid import UUID


ENGINE = '/internal/agent-training/v1/engine'
RUN = ENGINE + '/runs/stream'
PROBE = re.compile(r'[A-Za-z0-9_-]{1,80}')
TAG = re.compile(r'\bprobe_id\s*[=:]\s*([A-Za-z0-9_-]{1,80})\b')
MAX_BODY = 4 * 1024 * 1024


def probe_from(value):
    """Read a fixture label without recording original prompts or credentials."""
    if isinstance(value, dict):
        explicit = value.get('probe_id')
        if isinstance(explicit, str) and PROBE.fullmatch(explicit):
            return explicit
        for field in ('inputs', 'messages', 'content', 'text', 'query'):
            found = probe_from(value.get(field))
            if found:
                return found
    elif isinstance(value, list):
        for element in value:
            found = probe_from(element)
            if found:
                return found
    elif isinstance(value, str):
        tag = TAG.search(value)
        if tag:
            return tag[1]
    return None


class Quota:
    def __init__(self, output):
        self.output = output
        self.output.mkdir(parents=True, exist_ok=True)
        self.lock = Lock()
        self.phase = 0
        self.inflight = 0
        self.reset({})

    def reset(self, config):
        mode = config.get('mode', 'ungated')
        window_seconds = float(config.get('window_seconds', 3))
        max_requests = int(config.get('max_requests', 2))
        tokens_per_call = int(config.get('tokens_per_call', 100))
        max_tokens = int(config.get('max_tokens', max_requests * tokens_per_call))
        delay = float(config.get('delay_seconds', 0.05))
        denied = config.get('deny_probes', [])
        if (mode not in ('ungated', 'guarded') or not 0.1 <= window_seconds <= 120 or max_requests < 1
                or tokens_per_call < 1 or max_tokens < tokens_per_call or not 0 <= delay <= 15
                or not isinstance(denied, list)
                or any(not isinstance(p, str) or not PROBE.fullmatch(p) for p in denied)):
            raise ValueError('Invalid quota configuration')
        with self.lock:
            if self.inflight:
                raise ValueError('Wait for current streams and model requests to finish')
            self.phase += 1
            self.mode, self.window_seconds, self.delay = mode, window_seconds, delay
            self.max_requests, self.max_tokens, self.tokens_per_call = max_requests, max_tokens, tokens_per_call
            self.deny_probes = set(denied)
            self.origin = time.monotonic()
            self.routes = {}
            self.reserved = {}
            self.accepted = Counter()
            self.events = []
            self.phase_dir = self.output / f'{self.phase:02d}-{self.mode}-{time.time_ns()}'
            self.phase_dir.mkdir()
            self.add('reset', mode=self.mode, window_seconds=self.window_seconds,
                     max_requests=self.max_requests, max_tokens=self.max_tokens,
                     tokens_per_call=self.tokens_per_call, deny_probes=sorted(self.deny_probes))

    def add(self, kind, **values):
        # Caller holds lock so the evidence has the same order as decisions.
        now = time.monotonic()
        event = {'seq': len(self.events) + 1, 'event': kind, 'phase': self.phase,
                 'utc': datetime.now(timezone.utc).isoformat(), 'monotonic_seconds': now,
                 'elapsed_seconds': round(now - self.origin, 6),
                 'window': int((now - self.origin) // self.window_seconds), **values}
        self.events.append(event)
        with (self.phase_dir / 'events.jsonl').open('a', encoding='utf-8') as log:
            log.write(json.dumps(event, ensure_ascii=False) + '\n')
        return event

    def room(self, window, pending):
        calls = self.accepted[window] + pending + 1
        return calls <= self.max_requests and calls * self.tokens_per_call <= self.max_tokens

    def begin_run(self, probe, run_id, engine=None):
        with self.lock:
            previous = self.routes.get(probe)
            if previous and previous['run_id'] != run_id:
                self.add('probe_reused_by_different_run', probe_id=probe, run_id=run_id,
                         previous_run_id=previous['run_id'])
                raise ValueError('Probe label already belongs to a different run')
            route = self.routes.setdefault(probe, {'run_id': run_id, 'engine': engine or ('A', 'B')[len(self.routes) % 2]})
            attempt = self.add('proxy_attempt', probe_id=probe, run_id=run_id, engine=route['engine'])
            if self.mode == 'guarded':
                # Pending reservations carry through a window change until the model arrives.
                # This bounds actual calls per model window even if Dify starts close to rollover.
                if probe in self.reserved or not self.room(attempt['window'], len(self.reserved)):
                    self.add('pre_admission_reject', probe_id=probe, run_id=run_id, engine=route['engine'],
                             attempt_seq=attempt['seq'], reason='runtime_busy')
                    return route, attempt, False
                self.reserved[probe] = attempt['seq']
            self.inflight += 1
            self.add('proxy_forward', probe_id=probe, run_id=run_id, engine=route['engine'],
                     attempt_seq=attempt['seq'], pending=len(self.reserved))
            return route, attempt, True

    def end_run(self, probe, route, attempt, status, error=None):
        with self.lock:
            self.inflight -= 1
            # No model call was observed on this completed stream. Release its unused slot.
            if not error and self.reserved.get(probe) == attempt:
                self.reserved.pop(probe)
                self.add('reservation_released_unused', probe_id=probe, attempt_seq=attempt)
            self.add('proxy_finished', probe_id=probe, run_id=route['run_id'], engine=route['engine'],
                     attempt_seq=attempt, upstream_status=status, transport_error=error)

    def begin_model(self, probe, claimed_engine):
        with self.lock:
            self.inflight += 1
            route = self.routes.get(probe, {})
            attempt = self.reserved.pop(probe, None)
            arrived = self.add('model_attempt', probe_id=probe, run_id=route.get('run_id'), engine=route.get('engine'),
                               claimed_engine=claimed_engine, reservation_seq=attempt)
            window = arrived['window']
            details = {'probe_id': probe, 'run_id': route.get('run_id'), 'engine': route.get('engine'),
                       'reservation_seq': attempt, 'window': window}
            if not route:
                self.add('model_reject_invalid_probe', **details)
                return 400, self.tokens_per_call, self.delay
            if probe in self.deny_probes or not self.room(window, 0) or (self.mode == 'guarded' and attempt is None):
                reason = ('injected_429' if probe in self.deny_probes else
                          'missing_reservation' if self.mode == 'guarded' and attempt is None else 'shared_quota')
                self.add('model_reject_429', **details, reason=reason)
                return 429, self.tokens_per_call, self.delay
            self.accepted[window] += 1
            self.add('model_accept', **details, tokens=self.tokens_per_call)
            return 200, self.tokens_per_call, self.delay

    def end_model(self):
        with self.lock:
            self.inflight -= 1

    def stats(self):
        with self.lock:
            events = list(self.events)
            per_probe = Counter(e['probe_id'] for e in events if e['event'] == 'model_attempt')
            return {'mode': self.mode, 'phase': self.phase, 'directory': self.phase_dir.name,
                    'window_seconds': self.window_seconds, 'max_requests': self.max_requests,
                    'max_tokens': self.max_tokens, 'tokens_per_call': self.tokens_per_call,
                    'event_counts': dict(Counter(e['event'] for e in events)),
                    'model_attempts_by_probe': dict(per_probe),
                    'model_accept_by_window': dict(self.accepted),
                    'model_attempts_by_window': dict(Counter(e['window'] for e in events if e['event'] == 'model_attempt')),
                    'duplicate_model_probes': {p: n for p, n in per_probe.items() if n > 1},
                    'pending': dict(self.reserved), 'inflight': self.inflight, 'events': events}


class Handler(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, *_):
        # Request headers and full payloads never enter the diagnostic log.
        pass

    def read_body(self):
        if self.headers.get('Transfer-Encoding', '').lower() == 'chunked':
            chunks, size = [], 0
            while True:
                read = int(self.rfile.readline().split(b';', 1)[0], 16)
                if not read:
                    while self.rfile.readline() not in (b'\r\n', b'\n', b''):
                        pass
                    return b''.join(chunks)
                size += read
                if size > MAX_BODY:
                    raise ValueError('Request body exceeds fixture limit')
                chunks.append(self.rfile.read(read))
                self.rfile.read(2)
        size = int(self.headers.get('Content-Length', '0'))
        if not 0 <= size <= MAX_BODY:
            raise ValueError('Request body exceeds fixture limit')
        return self.rfile.read(size)

    def send_bytes(self, status, body, content_type):
        self.send_response(status)
        self.send_header('Content-Type', content_type)
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def send_json(self, status, obj):
        return self.send_bytes(status, json.dumps(obj, ensure_ascii=False).encode(), 'application/json')

    def do_GET(self):
        path = urlsplit(self.path).path
        if path == '/control/stats':
            return self.send_json(200, self.server.quota.stats())
        if path == '/health':
            return self.send_json(200, {'ok': True})
        if path.startswith(ENGINE + '/'):
            return self.forward('A', b'')
        return self.send_json(404, {'error': 'Unknown fixture path'})

    def do_POST(self):
        path = urlsplit(self.path).path
        try:
            body = self.read_body()
            if path in (RUN, '/control/reset', '/model', '/v1/chat/completions'):
                payload = json.loads(body or '{}')
                if not isinstance(payload, dict):
                    raise ValueError('Request must be a JSON object')
                if path == '/control/reset':
                    self.server.quota.reset(payload)
                    return self.send_json(200, self.server.quota.stats())
                probe = probe_from(payload)
                if not probe:
                    raise ValueError('Missing fixture probe_id')
                if path == RUN:
                    return self.dispatch(payload, body, probe)
                return self.invoke(payload, probe)
            if path.startswith(ENGINE + '/'):
                run_id = path.removesuffix('/stop').rsplit('/', 1)[-1]
                with self.server.quota.lock:
                    engine = next((r['engine'] for r in self.server.quota.routes.values() if r['run_id'] == run_id), 'A')
                return self.forward(engine, body)
            return self.send_json(404, {'error': 'Unknown fixture path'})
        except (BrokenPipeError, ConnectionResetError):
            self.close_connection = True
        except (ValueError, TypeError, KeyError, AttributeError) as error:
            self.send_json(400, {'error': type(error).__name__, 'message': 'Invalid quota fixture request'})

    def dispatch(self, payload, body, probe):
        run_id = str(UUID(payload['run_id']))
        explicit = self.headers.get('X-Fixture-Engine')
        if explicit not in (None, 'A', 'B'):
            raise ValueError('Invalid fixture engine')
        quota = self.server.quota
        route, attempt, allowed = quota.begin_run(probe, run_id, explicit)
        seq = attempt['seq']
        if not allowed:
            # Exact pre-start SSE contract consumed by the existing PostgreSQL dispatcher.
            data = {'event': 'error', 'code': 'runtime_busy', 'message': 'Shared fixture quota exhausted'}
            return self.send_bytes(200, ('data: ' + json.dumps(data) + '\n\n').encode(), 'text/event-stream')
        archive = quota.phase_dir / f'upstream-{seq:05d}-{route["engine"]}-{run_id}.sse'
        status, error = None, None
        try:
            status, error = self.forward(route['engine'], body, archive)
        finally:
            quota.end_run(probe, route, seq, status, error)

    def invoke(self, payload, probe):
        quota = self.server.quota
        status, token_count, delay = quota.begin_model(probe, payload.get('engine') if payload.get('engine') in ('A', 'B') else None)
        try:
            if status == 400:
                return self.send_json(400, {'error': 'Unknown fixture probe'})
            if status == 429:
                return self.send_json(429, {'error': {'type': 'rate_limit_error', 'code': 'rate_limit_exceeded',
                                                       'message': 'Shared fixture quota exhausted'}, 'probe_id': probe})
            time.sleep(delay)
            reply = f'fixture result {probe}'
            usage = {'prompt_tokens': token_count - 1, 'completion_tokens': 1, 'total_tokens': token_count}
            info = {'id': 'chatcmpl-quota-' + probe, 'created': int(time.time()), 'model': 'quota-fixture'}
            if payload.get('stream') is True:
                common = {**info, 'object': 'chat.completion.chunk'}
                events = [{**common, 'choices': [{'index': 0, 'delta': {'role': 'assistant', 'content': reply}, 'finish_reason': None}]},
                          {**common, 'choices': [{'index': 0, 'delta': {}, 'finish_reason': 'stop'}]},
                          {**common, 'choices': [], 'usage': usage}]
                body = ''.join('data: ' + json.dumps(event) + '\n\n' for event in events) + 'data: [DONE]\n\n'
                return self.send_bytes(200, body.encode(), 'text/event-stream')
            return self.send_json(200, {**info, 'object': 'chat.completion', 'probe_id': probe, 'result': reply,
                                        'usage': usage, 'choices': [{'index': 0, 'finish_reason': 'stop',
                                        'message': {'role': 'assistant', 'content': reply}}]})
        finally:
            quota.end_model()

    def forward(self, engine, body, archive=None):
        origin = self.server.engines[engine]
        connection_type = http.client.HTTPConnection if origin.scheme == 'http' else http.client.HTTPSConnection
        conn = connection_type(origin.hostname, origin.port, timeout=self.server.forward_timeout)
        headers = {name: self.headers[name] for name in ('Authorization', 'Content-Type', 'Accept') if name in self.headers}
        status = None
        try:
            conn.request(self.command, origin.path.rstrip('/') + self.path, body=body or None, headers=headers)
            upstream = conn.getresponse()
            status = upstream.status
            self.send_response(status)
            self.send_header('Content-Type', upstream.headers.get('Content-Type', 'application/octet-stream'))
            self.send_header('Transfer-Encoding', 'chunked')
            self.end_headers()
            with (archive.open('wb') if archive else nullcontext()) as log:
                while True:
                    chunk = upstream.read1(8192)
                    if not chunk:
                        break
                    if archive:
                        log.write(chunk)
                    self.wfile.write(f'{len(chunk):X}\r\n'.encode() + chunk + b'\r\n')
                    self.wfile.flush()
            self.wfile.write(b'0\r\n\r\n')
            return status, None
        except (OSError, http.client.HTTPException) as error:
            if status is None:
                self.send_json(502, {'error': 'Isolated Dify upstream unavailable'})
            self.close_connection = True
            return status, type(error).__name__
        finally:
            conn.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--bind', default='127.0.0.1')
    parser.add_argument('--port', type=int, default=47192)
    parser.add_argument('--engine-a', type=urlsplit, required=True)
    parser.add_argument('--engine-b', type=urlsplit, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--forward-timeout', type=float, default=35)
    args = parser.parse_args()
    if any(origin.scheme not in ('http', 'https') or not origin.hostname or origin.username or origin.query or origin.fragment
           for origin in (args.engine_a, args.engine_b)):
        parser.error('Engine arguments must be HTTP(S) origins without credentials')
    server = ThreadingHTTPServer((args.bind, args.port), Handler)
    server.engines = {'A': args.engine_a, 'B': args.engine_b}
    server.forward_timeout = args.forward_timeout
    server.quota = Quota(args.output)
    print(f'Model quota fixture ready on {server.server_address[0]}:{server.server_address[1]}', flush=True)
    server.serve_forever()


if __name__ == '__main__':
    main()
