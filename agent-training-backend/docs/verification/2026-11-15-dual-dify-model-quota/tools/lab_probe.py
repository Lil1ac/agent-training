"""Isolated quota experiment fixtures. Lab, PostgreSQL and Dify remain real."""

import argparse
import base64
import hashlib
import hmac
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import re
from threading import Barrier, Lock
from concurrent.futures import ThreadPoolExecutor
import time
from urllib.parse import urlsplit
from uuid import NAMESPACE_URL, UUID, uuid4, uuid5


def graph(model_url):
    # 通过真实 Dify HTTP 节点调用隔离网内的模拟模型，避免复用日常模型凭据。
    is_openai = urlsplit(model_url).path.endswith('/chat/completions')
    body = ({'model': 'quota-mock', 'stream': False, 'messages': [
        {'role': 'user', 'content': 'probe_id={{#start.probe_id#}}'}]}
        if is_openai else {'probe_id': '{{#start.probe_id#}}'})
    return {
        'nodes': [
            {'id': 'start', 'type': 'start', 'data': {'title': '输入', 'type': 'start', 'variables': [
                {'variable': 'probe_id', 'label': 'Probe identifier', 'type': 'text-input',
                 'required': True, 'max_length': 80}]}},
            {'id': 'model', 'type': 'http-request', 'data': {
                'title': '隔离模拟模型', 'type': 'http-request', 'method': 'post', 'url': model_url,
                'authorization': {'type': 'no-auth'}, 'headers': 'Content-Type: application/json', 'params': '',
                'body': {'type': 'json', 'data': [{'type': 'text', 'key': '', 'value': json.dumps(body)}]},
                'timeout': {'connect': 5, 'read': 20, 'write': 5}, 'retry_config': {'retry_enabled': False},
            }},
            {'id': 'end', 'type': 'end', 'data': {'title': '结果', 'type': 'end', 'outputs': [
                {'variable': 'result', 'value_selector': ['model', 'body'], 'value_type': 'string'},
                {'variable': 'status', 'value_selector': ['model', 'status_code'], 'value_type': 'number'}]}},
        ],
        'edges': [
            {'id': f'{source}-{target}', 'source': source, 'target': target, 'sourceHandle': 'source',
             'targetHandle': 'target', 'data': {'sourceType': source_type, 'targetType': target_type}}
            for source, target, source_type, target_type in (
                ('start', 'model', 'start', 'http-request'), ('model', 'end', 'http-request', 'end'))
        ],
    }


def _secret():
    value = os.environ['JWT_SECRET'].encode()
    if len(value) < 32:
        raise ValueError('Set a dedicated isolated JWT_SECRET of at least 32 bytes')
    return value


def _jwt_digest(secret):
    bits = 512 if len(secret) >= 64 else 384 if len(secret) >= 48 else 256
    return f'HS{bits}', getattr(hashlib, f'sha{bits}')


def _base64(value):
    return base64.urlsafe_b64encode(value).rstrip(b'=').decode()


def user_headers(user):
    secret = _secret()
    algorithm, digest = _jwt_digest(secret)
    now = int(time.time())
    header = _base64(json.dumps({'alg': algorithm, 'typ': 'JWT'}).encode())
    payload = _base64(json.dumps({'sub': user, 'username': 'quota-verification', 'role': 'student',
                                  'type': 'access', 'iat': now, 'exp': now + 900}).encode())
    signed = f'{header}.{payload}'
    signature = _base64(hmac.new(secret, signed.encode(), digest).digest())
    return {'Authorization': f'Bearer {signed}.{signature}', 'X-User-Id': user}


def _valid_service_token(authorization, secret):
    if not authorization.startswith('Bearer '):
        return False
    try:
        header, claims, signature = authorization.removeprefix('Bearer ').split('.')
        algorithm, digest = _jwt_digest(secret)
        signature_expected = _base64(hmac.new(secret, f'{header}.{claims}'.encode(), digest).digest())
        if not hmac.compare_digest(signature_expected, signature):
            return False
        header_data, claim_data = [json.loads(base64.urlsafe_b64decode(x + '=' * (-len(x) % 4)))
                                   for x in (header, claims)]
        return (header_data.get('alg') == algorithm and claim_data.get('sub') == 'agent-service-lab'
                and claim_data.get('type') == 'service' and claim_data.get('scope') == 'agent-training-internal'
                and claim_data.get('exp', 0) > time.time())
    except (TypeError, ValueError):
        return False


def write_json(path, data):
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def serve(options):
    options.output.mkdir(parents=True, exist_ok=True)
    secret = _secret()
    published = {'id': options.task_id, 'publishedVersionId': str(uuid5(NAMESPACE_URL, options.task_id)),
                 'name': 'Isolated model quota probe', 'difyAppMode': 'workflow',
                 'publishStatus': 'PUBLISHED', 'templateGraph': {'graph': graph(options.model_url)}}
    requests_lock = Lock()
    write_json(options.output / 'task-fixture.json', published)

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *_args):
            # 只记录指定字段，服务 JWT 和请求头不写入日志。
            pass

        def respond(self, value, status=200):
            output = json.dumps({'code': status, 'data': value}, ensure_ascii=False).encode()
            self.send_response(status)
            self.send_header('Content-Type', 'application/json')
            self.send_header('Content-Length', str(len(output)))
            self.end_headers()
            self.wfile.write(output)

        def log_event(self, entry):
            with requests_lock, (options.output / 'task-execution.jsonl').open('a', encoding='utf-8') as file:
                file.write(json.dumps({'at': time.time(), **entry}, ensure_ascii=False) + '\n')

        def do_GET(self):
            if self.path == '/healthz':
                return self.respond({'ready': True})
            if not _valid_service_token(self.headers.get('Authorization', ''), secret):
                return self.respond(None, 401)
            task_path = '/internal/tasks/' + options.task_id
            if self.path in (task_path, f"{task_path}/versions/{published['publishedVersionId']}"):
                self.log_event({'kind': 'task_read', 'task_id': options.task_id})
                return self.respond(published)
            return self.respond(None, 404)

        def do_POST(self):
            if not _valid_service_token(self.headers.get('Authorization', ''), secret):
                return self.respond(None, 401)
            try:
                length = int(self.headers.get('Content-Length', '0'))
                if not 0 < length <= 2 * 1024 * 1024:
                    return self.respond(None, 400)
                body = json.loads(self.rfile.read(length))
            except (TypeError, ValueError):
                return self.respond(None, 400)
            if self.path == '/internal/tasks/batch' and isinstance(body, list):
                return self.respond([published] if options.task_id in body else [])
            if self.path == '/internal/executions/save-trace' and isinstance(body, dict):
                try:
                    run_id = str(UUID(body['id']))
                except (KeyError, TypeError, ValueError):
                    return self.respond(None, 400)
                if body.get('taskId') != options.task_id:
                    return self.respond(None, 400)
                self.log_event({'kind': 'audit_write', 'run_id': run_id, 'status': body.get('status'),
                                'task_id': options.task_id})
                return self.respond({'id': run_id})
            return self.respond(None, 404)

    print(f'stub listening on {options.bind}:{options.port}', flush=True)
    with ThreadingHTTPServer((options.bind, options.port), Handler) as server:
        server.serve_forever()


def run_request(lab, body, output, suffix, barrier=None):
    import httpx

    probe = body['inputs']['probe_id']
    if barrier is not None:
        barrier.wait(timeout=15)
    started = time.time()
    result = {'probe_id': probe, 'request_id': body['requestId'], 'start_at': started,
              'sse_path': f'{probe}{suffix}.sse'}
    try:
        with (output / result['sse_path']).open('wb') as stream, httpx.Client(
                base_url=lab, timeout=65, trust_env=False) as client:
            with client.stream('POST', '/api/lab/experiment/execute/stream',
                               headers=user_headers(body['userId']), json=body) as response:
                result['http_status'] = response.status_code
                result['content_type'] = response.headers.get('content-type', '')
                for chunk in response.iter_bytes():
                    stream.write(chunk)
    except httpx.HTTPError as error:
        result['transport_error'] = type(error).__name__
    result['elapsed_ms'] = round((time.time() - started) * 1000, 2)
    data = (output / result['sse_path']).read_text(encoding='utf-8')
    events = []
    for line in data.splitlines():
        if line.startswith('data:'):
            try:
                events.append(json.loads(line.partition(':')[2].strip()))
            except ValueError:
                continue
    receipts = [event.get('data', {}) for event in events if event.get('event') == 'run_receipt']
    result.update({'run_ids': list(dict.fromkeys(r.get('runId') for r in receipts if r.get('runId'))),
                   'receipt_statuses': [r.get('status') for r in receipts],
                   'engine_started_events': sum(event.get('event') == 'workflow_started' for event in events),
                   'engine_terminals': [event.get('data', {}) for event in events
                                        if event.get('event') == 'workflow_finished'],
                   'error_events': [event for event in events if event.get('event') == 'error']})
    if not events:
        try:
            result['error_body'] = json.loads(data)
        except ValueError:
            result['error_body'] = data[:250]
    return result


def batch(options):
    import httpx

    options.output.mkdir(parents=True, exist_ok=True)
    manifest = options.output / 'requests.json'
    if options.replay:
        saved = json.loads(manifest.read_text(encoding='utf-8'))
        accepted = next(body for body in saved if body['inputs']['probe_id'] == options.replay)
        result = run_request(options.lab, accepted, options.output, '.replay')
        write_json(options.output / f'{options.replay}-replay.json', result)
        print(json.dumps(result, ensure_ascii=False), flush=True)
        return
    if manifest.exists():
        raise FileExistsError(f'Use a fresh batch output path: {options.output}')
    if not options.prefix or not re.fullmatch(r'[A-Za-z0-9_-]{1,60}', options.prefix):
        raise ValueError('--prefix must name the batch with letters, digits, underscores or hyphens')
    if not 1 <= options.count <= 50:
        raise ValueError('--count must be between 1 and 50 for this isolated experiment')
    source = graph(options.model_url)
    bodies = [{'requestId': str(uuid4()), 'userId': str(uuid4()), 'taskId': options.task_id, 'graph': source,
               'inputs': {'probe_id': f'{options.prefix}-{i + 1:02d}'}} for i in range(options.count)]
    write_json(manifest, bodies)
    barrier = Barrier(len(bodies))
    with ThreadPoolExecutor(max_workers=len(bodies)) as pool:
        jobs = [pool.submit(run_request, options.lab, body, options.output, '', barrier) for body in bodies]
        results = [job.result() for job in jobs]
    write_json(options.output / 'results.json', results)
    print(json.dumps([{'probe_id': r['probe_id'], 'status': r.get('http_status'), 'run_ids': r['run_ids'],
                       'receipts': r['receipt_statuses'], 'terminals': [t.get('status') for t in r['engine_terminals']]}
                      for r in results], ensure_ascii=False), flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest='command', required=True)
    for name in ('serve', 'batch'):
        sub = commands.add_parser(name)
        sub.add_argument('--task-id', type=lambda value: str(UUID(value)), required=True)
        sub.add_argument('--model-url', required=True)
        sub.add_argument('--output', type=Path, required=True)
        if name == 'serve':
            sub.add_argument('--bind', default='127.0.0.1')
            sub.add_argument('--port', type=int, default=47193)
        else:
            sub.add_argument('--lab', required=True)
            sub.add_argument('--prefix')
            sub.add_argument('--count', type=int, default=6)
            sub.add_argument('--replay')
    option = parser.parse_args()
    (serve if option.command == 'serve' else batch)(option)
