"""用于实训流程验收的一次性 Dify 引擎。依赖本机缓存的 Docker 镜像。"""

import json
import os
import secrets
import subprocess
import time
from contextlib import ExitStack, contextmanager
from dataclasses import dataclass, field
from pathlib import Path
from uuid import uuid4

import httpx

from verify_release_smoke import require_local_docker

ROOT = Path(__file__).resolve().parents[2]
ENGINE_PATH = "/internal/agent-training/v1/engine"
INGRESS_CONFIG = """
server {
    listen 8080;
    access_log off;
    resolver 127.0.0.11 valid=5s ipv6=off;
    location /internal/agent-training/v1/engine/ {
        set $target http://api:5001;
        proxy_pass $target$request_uri;
        proxy_http_version 1.1;
        proxy_set_header Connection "";
        proxy_buffering off;
        proxy_read_timeout 180s;
        client_max_body_size 4m;
    }
    location / { return 404; }
}
"""


@dataclass(frozen=True)
class ReleaseDify:
    url: str
    token: str = field(repr=False)
    image_id: str


def docker(*args, timeout=60, check=True, redact=(), env=None):
    try:
        result = subprocess.run(
            ["docker", *args], capture_output=True, encoding="utf-8", errors="replace", timeout=timeout, env=env,
        )
    except subprocess.TimeoutExpired:
        raise RuntimeError(f"Dify 验收 Docker {args[0]} 超过 {timeout} 秒") from None
    if check and result.returncode:
        detail = (result.stderr or result.stdout)[-2500:]
        for value in redact:
            detail = detail.replace(value, "[redacted]")
        raise RuntimeError(f"Dify 验收 Docker {args[0]} 失败：{detail.strip()}")
    return result


def remove(*args):
    result = docker(*args, check=False)
    error = result.stderr.casefold()
    # 启动命令失败或超时时，资源可能尚未创建。
    if result.returncode and "no such" not in error and not ("error response from daemon" in error and "not found" in error):
        raise RuntimeError(f"临时 Docker 资源清理失败：{args[-1]}")


def wait_until(probe, seconds, failure):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if probe():
            return
        time.sleep(0.5)
    raise RuntimeError(failure)


def smoke(client):
    # 用真实沙箱渲染模板，确保 API 启动成功和工作流完整执行都得到验证。
    nodes = [
        {"id": "start", "data": {"type": "start", "title": "Start", "variables": [
            {"variable": "text", "label": "Text", "type": "text-input", "required": True, "max_length": 80},
        ]}},
        {"id": "format", "data": {"type": "template-transform", "title": "Format", "template": "# {{ text }}",
                                  "variables": [{"variable": "text", "value_selector": ["start", "text"]}]}},
        {"id": "end", "data": {"type": "end", "title": "End", "outputs": [
            {"variable": "result", "value_selector": ["format", "output"], "value_type": "string"},
        ]}},
    ]
    edges = [
        {"id": f"{source['id']}-{target['id']}", "source": source["id"], "target": target["id"],
         "sourceHandle": "source", "targetHandle": "target",
         "data": {"sourceType": source["data"]["type"], "targetType": target["data"]["type"]}}
        for source, target in zip(nodes, nodes[1:])
    ]
    run_id = str(uuid4())
    with client.stream("POST", ENGINE_PATH + "/runs/stream", json={
        "mode": "workflow", "run_id": run_id, "task_id": str(uuid4()), "user": str(uuid4()),
        "graph": {"nodes": nodes, "edges": edges}, "inputs": {"text": "isolated-workflow"},
    }) as response:
        response.raise_for_status()
        events = [json.loads(line[5:]) for line in response.iter_lines() if line.startswith("data:")]
    terminal = next((event["data"] for event in events if event.get("event") == "workflow_finished"), {})
    if (terminal.get("status"), terminal.get("workflow_id"), terminal.get("outputs")) != (
            "succeeded", run_id, {"result": "# isolated-workflow"}):
        error = next((event for event in events if event.get("event") == "error"), {})
        reason = terminal.get("error") or error.get("code") or terminal.get("status") or "缺少结束事件"
        raise RuntimeError(f"一次性 Dify 的原生模板转换冒烟失败：{str(reason)[:800]}")


@contextmanager
def release_dify():
    require_local_docker()
    marker = "atp-release-dify-" + uuid4().hex[:10]
    ingress_network = marker + "-ingress"
    image = "agent-training/release-dify:" + marker
    workspace = str(uuid4())
    token, password, secret, sandbox_key = (secrets.token_hex(32) for _ in range(4))
    redact = (token, password, secret, sandbox_key)

    with ExitStack() as resources:
        resources.callback(remove, "image", "rm", image)
        docker("build", "--network=none", "--pull=false", "-t", image,
               str(ROOT / "dify-snapshot-runtime"), timeout=360)
        image_id = docker("image", "inspect", "--format", "{{.Id}}", image).stdout.strip()
        resources.callback(remove, "network", "rm", marker)
        docker("network", "create", "--internal", marker)
        resources.callback(remove, "network", "rm", ingress_network)
        docker("network", "create", ingress_network)

        def start(service, container_image, environment=None, options=(), command=(), network=marker):
            name = f"{marker}-{service}"
            resources.callback(remove, "rm", "-fv", name)
            # Docker 从子进程环境注入这些键，测试令牌不写入命令行参数。
            environment = environment or {}
            flags = [item for key in environment for item in ("-e", key)]
            docker("run", "--pull=never", "-d", "--name", name, "--network", network,
                   "--network-alias", service, "--label", "agent-training.release-dify=true",
                   *options, *flags, container_image, *command, redact=redact, env={**os.environ, **environment})
            return name

        pg = start("pg", "postgres:15", {"POSTGRES_DB": "dify", "POSTGRES_PASSWORD": password},
                   options=("--tmpfs", "/var/lib/postgresql/data"))
        start("redis", "redis:7", options=("--tmpfs", "/data"),
              command=("redis-server", "--save", "", "--appendonly", "no"))
        # Dify 原生模板节点发送 enable_network=true。容器的外部访问仍由 Docker 内部网络阻断。
        sandbox = start("sandbox", "langgenius/dify-sandbox:0.2.12",
                        {"API_KEY": sandbox_key, "ENABLE_NETWORK": "true", "GIN_MODE": "release"})
        wait_until(
            lambda: docker("exec", pg, "pg_isready", "-h", "127.0.0.1", "-U", "postgres", "-d", "dify",
                           check=False).returncode == 0,
            40, "一次性 Dify PostgreSQL 未完成启动",
        )
        api = start("api", image, {
            "MODE": "api", "MIGRATION_ENABLED": "true", "SECRET_KEY": secret,
            "DB_HOST": "pg", "DB_USERNAME": "postgres", "DB_PASSWORD": password, "DB_DATABASE": "dify",
            "REDIS_HOST": "redis", "CELERY_BROKER_URL": "redis://redis:6379/1",
            "AGENT_TRAINING_ENGINE_WORKSPACE_ID": workspace, "AGENT_TRAINING_SNAPSHOT_TOKEN": token,
            "STORAGE_TYPE": "opendal", "OPENDAL_SCHEME": "fs", "OPENDAL_FS_ROOT": "/tmp/atp-release-storage",
            "CODE_EXECUTION_ENDPOINT": "http://sandbox:8194", "CODE_EXECUTION_API_KEY": sandbox_key,
            "SERVER_WORKER_AMOUNT": "1", "SERVER_WORKER_CONNECTIONS": "32",
        })
        # Docker 禁止直接发布内部网络端口。只有代理加入第二张网络并监听宿主回环地址。
        ingress = start("ingress", "nginx:latest", options=("-p", "127.0.0.1::8080", "--entrypoint", "sh"),
                        command=("-c", "printf '%s\\n' \"$1\" > /etc/nginx/conf.d/default.conf; "
                                 "exec nginx -g 'daemon off;'", "ingress", INGRESS_CONFIG), network=ingress_network)
        docker("network", "connect", marker, ingress)
        address = docker("port", ingress, "8080/tcp").stdout.strip()
        engine = ReleaseDify("http://" + address, token, image_id)

        with httpx.Client(base_url=engine.url, trust_env=False, timeout=httpx.Timeout(40, connect=1),
                          headers={"Authorization": "Bearer " + token}) as client:
            def api_ready():
                try:
                    return client.get(ENGINE_PATH + "/capacity", timeout=2).status_code == 200
                except httpx.TransportError:
                    return False

            try:
                wait_until(api_ready, 120, "一次性 Dify API 未完成启动")
                # 复用 Dify 原生迁移。最小工作区只需 tenant，不创建用户账号、应用或模型绑定。
                docker("exec", pg, "psql", "-Xq", "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", "dify", "-c",
                       f"INSERT INTO tenants (id, name) VALUES ('{workspace}', 'Workflow verification')")
                smoke(client)
            except RuntimeError as error:
                # 仅在失败时读独立容器的末端日志，并过滤本轮生成的凭据。
                tail = str(error)
                for container in (api, sandbox):
                    detail = docker("logs", "--tail", "12", container, check=False)
                    tail += "\n" + (detail.stdout + detail.stderr)[-2000:]
                for value in redact:
                    tail = tail.replace(value, "[redacted]")
                raise RuntimeError(tail.strip()) from None
        yield engine


if __name__ == "__main__":
    with release_dify():
        print("一次性 Dify 原生模板工作流验收通过")
