"""在本机以六个发布 JAR 启动一次性实训验收环境。"""

import base64
from contextlib import ExitStack, contextmanager
from dataclasses import dataclass, field
import os
from pathlib import Path
import secrets
import socket
import subprocess
import sys
from tempfile import TemporaryDirectory
import time
from urllib.parse import urlsplit
from uuid import UUID, uuid4
from zipfile import ZipFile

from verify_release_smoke import (
    ROOT, SYSTEM_ENV_KEYS, database, database_sql, discovery_config, docker,
    docker_loopback_address, locate_java, owned_container, production_env, request_json,
    require, require_local_docker, response_data, start_jar,
)


BUSINESS_SERVICES = ("user", "task", "execution", "lab", "dify-admin")
SERVICES = (*BUSINESS_SERVICES, "gateway")
REDIS_IMAGE = "redis:7"
STARTUP_BATCH_SIZE = 3


@dataclass(frozen=True)
class ClassroomPlatform:
    gateway_url: str
    teacher_headers: dict[str, str] = field(repr=False)
    teacher_credentials: dict[str, str] = field(repr=False)


@contextmanager
def redis():
    name = f"agent-classroom-redis-{uuid4().hex}"
    password = secrets.token_hex(24)
    with owned_container(name):
        created = docker(
            "run", "--detach", "--pull=never", "--name", name,
            "--publish", "127.0.0.1::6379", "--tmpfs", "/data", "--env", "REDIS_PASSWORD",
            REDIS_IMAGE, "sh", "-c", 'exec redis-server --requirepass "$REDIS_PASSWORD" --save "" --appendonly no',
            env={**os.environ, "REDIS_PASSWORD": password}, check=False,
        )
        require(created.returncode == 0, f"隔离 Redis 无法创建，请确认本机 Docker 中已有 {REDIS_IMAGE}")
        deadline = time.monotonic() + 20
        while docker("exec", name, "sh", "-c", 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping',
                     check=False).stdout.strip() != b"PONG":
            require(time.monotonic() < deadline, "隔离 Redis 启动超时")
            time.sleep(0.25)
        host, port = docker_loopback_address(name, 6379).split(":")
        yield {
            "SPRING_DATA_REDIS_HOST": host,
            "SPRING_DATA_REDIS_PORT": port,
            "SPRING_DATA_REDIS_PASSWORD": password,
        }


def prepare_database_roles(container, jdbc_url):
    # 与正式部署使用相同的表归属和授予规则，维护账号仅在准备阶段使用。
    result = subprocess.run(
        [sys.executable, "-B", str(ROOT / "scripts/database/service_roles.py"), "apply",
         "--container", container, "--database", "verification", "--admin-user", "postgres"],
        capture_output=True, timeout=45,
    )
    require(result.returncode == 0, "实训验收数据库权限初始化失败")
    grants = []
    configs = {}
    for service in BUSINESS_SERVICES:
        role = "agent_" + service.replace("-", "_")
        password = secrets.token_hex(24)
        grants.append(f"ALTER ROLE {role} LOGIN PASSWORD '{password}';")
        configs[service] = {
            "SPRING_PROFILES_ACTIVE": "prod,db-isolated",
            "SPRING_DATASOURCE_URL": jdbc_url,
            "SPRING_DATASOURCE_USERNAME": role,
            "SPRING_DATASOURCE_PASSWORD": password,
        }
    database_sql(container, "\n".join(grants).encode())
    return configs


def register_teacher(gateway_url, container):
    base = "/agent/api/users"
    username = f"classroom_teacher_{uuid4().hex[:12]}"
    credentials = {"username": username, "password": secrets.token_hex(20)}
    account = response_data(request_json(gateway_url, "注册实训测试账号", base + "/register", body=credentials))
    require(account.get("username") == username and account.get("role") == "student", "教师夹具账号来源不符")
    user_id = str(UUID(account["id"]))
    # 平台允许公开注册学生。只给刚创建的合成账号赋予教师角色，认证仍走 User 登录。
    changed_id = database_sql(container, f"""
        UPDATE users SET role='teacher' WHERE id='{user_id}' AND username='{username}'
            AND role='student' AND deleted=0 AND external_id IS NULL
        RETURNING id;
    """.encode())
    require(changed_id == user_id, "未准确更新一条测试发布者记录")
    login = response_data(request_json(gateway_url, "登录测试发布者", base + "/login", body=credentials))
    require(login.get("userId") == user_id and login.get("role") == "teacher" and login.get("token"),
            "测试发布者登录未获得预期身份")
    return {"Authorization": "Bearer " + login["token"]}, credentials


def engine_environment(url, token):
    url = url.rstrip("/")
    endpoint = urlsplit(url)
    require(endpoint.scheme == "http" and endpoint.hostname == "127.0.0.1"
            and endpoint.port and not endpoint.username and not endpoint.password
            and not endpoint.path and not endpoint.query and not endpoint.fragment and token,
            "实训验收需要明确的独立本机 Dify 地址和访问令牌")
    return {
        "DIFY_SNAPSHOT_RUNTIME_URL": url,
        "DIFY_SNAPSHOT_RUNTIME_TOKEN": token,
        "DIFY_API_BASE_URL": url,
        "DIFY_APP_BASE_URL": url + "/v1",
        "DIFY_AUTH_EMAIL": "classroom-smoke@example.invalid",
        "DIFY_AUTH_PASSWORD": secrets.token_hex(20),
        "DIFY_KNOWLEDGE_API_KEY": secrets.token_hex(20),
        "MODEL_CREDENTIAL_ENCRYPTION_KEY": base64.b64encode(secrets.token_bytes(32)).decode(),
        "SHUI_SHAN_BASE_URL": "http://127.0.0.1:9",
        "SHUI_SHAN_FRONTEND_URL": "http://127.0.0.1:9/agent/",
    }


@contextmanager
def classroom_platform(jars, engine_url, engine_token):
    engine = engine_environment(engine_url, engine_token)
    schemas = []
    for service in BUSINESS_SERVICES:
        with ZipFile(jars[service]) as package:
            schemas.append(package.read("BOOT-INF/classes/schema.sql"))
    require_local_docker()
    common = production_env(secrets.token_hex(32))
    java = locate_java({key: value for key, value in common.items() if key.upper() in SYSTEM_ENV_KEYS})
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as stack:
        workdir = Path(stack.enter_context(TemporaryDirectory(prefix="release-classroom-", dir=cache)))
        container, pg = stack.enter_context(database(b"\n".join(schemas)))
        pg_configs = prepare_database_roles(container, pg["SPRING_DATASOURCE_URL"])
        cache_config = stack.enter_context(redis())

        # 先保留本轮全部端口。分批并行启动降低 JVM 和 Spring 初始化的内存峰值。
        sockets = {name: stack.enter_context(socket.socket()) for name in SERVICES}
        for reservation in sockets.values():
            reservation.bind(("127.0.0.1", 0))
        ports = {name: reservation.getsockname()[1] for name, reservation in sockets.items()}
        urls = {name: f"http://127.0.0.1:{port}" for name, port in ports.items()}
        discovery = discovery_config({name: urls[name] for name in BUSINESS_SERVICES})
        for index in range(0, len(SERVICES), STARTUP_BATCH_SIZE):
            waiters = {}
            for name in SERVICES[index:index + STARTUP_BATCH_SIZE]:
                config = {
                    **common, **engine, **cache_config, **pg_configs.get(name, {}),
                    "SERVER_PORT": str(ports[name]), "SPRING_APPLICATION_JSON": discovery,
                }
                sockets[name].close()
                waiters[name] = stack.enter_context(start_jar(java, name, jars[name], workdir, config))
            for service, wait_ready in waiters.items():
                require(wait_ready() == urls[service], f"{service} JAR 未在本轮指定端口就绪")
        gateway_url = urls["gateway"]
        health = request_json(gateway_url, "测试网关健康检查", "/actuator/health")
        require(health == {"status": "UP"}, "测试网关健康检查未就绪")
        teacher_headers, teacher_credentials = register_teacher(gateway_url, container)
        yield ClassroomPlatform(gateway_url, teacher_headers, teacher_credentials)
