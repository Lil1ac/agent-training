"""在本机以六个发布 JAR 启动一次性实训验收环境。"""

import base64
import hashlib
import json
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

from local_postgres import LocalPostgres, postgres_instance
from verify_release_smoke import (
    ROOT, SYSTEM_ENV_KEYS, database, database_sql as docker_sql, discovery_config, docker,
    docker_loopback_address, jar_path, locate_java, owned_container, production_env, request_json,
    require, require_local_docker, response_data, start_jar,
)


BUSINESS_SERVICES = ("user", "task", "execution", "lab", "resource")
SERVICES = (*BUSINESS_SERVICES, "gateway")
REDIS_IMAGE = "redis:7"
REDIS_DATABASE = "0"
STARTUP_BATCH_SIZE = 3


@dataclass(frozen=True)
class ClassroomPlatform:
    gateway_url: str
    teacher_headers: dict[str, str] = field(repr=False)
    teacher_credentials: dict[str, str] = field(repr=False)
    database: object = field(default=None, repr=False)
    quota_redis: str | None = field(default=None, repr=False)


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
        yield name, {
            "SPRING_DATA_REDIS_HOST": host,
            "SPRING_DATA_REDIS_PORT": port,
            "SPRING_DATA_REDIS_PASSWORD": password,
            "SPRING_DATA_REDIS_DATABASE": REDIS_DATABASE,
        }


def database_sql(container, sql):
    if isinstance(container, LocalPostgres):
        return container.sql(sql)
    return docker_sql(container, sql)


def prepare_database_roles(container, jdbc_url):
    # 与正式部署使用相同的表归属和授予规则，维护账号仅在准备阶段使用。
    if isinstance(container, LocalPostgres):
        container.prepare_roles()
    else:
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


def snapshot_packages(backend, directory):
    # 在独立目录启动读过并计算摘要的字节，避免并行打包替换相同版本号的 JAR。
    jars, fingerprints = {}, {}
    for service in SERVICES:
        source = jar_path(backend, service)
        jars[service] = directory / source.name
        digest = hashlib.sha256()
        with source.open("rb") as stream, jars[service].open("xb") as copy:
            for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                copy.write(chunk)
                digest.update(chunk)
        fingerprints[service] = digest.hexdigest()
    return jars, fingerprints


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


def deployment_environment(model_url=None, lesson_url=None):
    settings = {"SHUI_SHAN_BASE_URL": "http://127.0.0.1:9", "SHUI_SHAN_FRONTEND_URL": "http://127.0.0.1:9/agent/"}
    for url in (model_url, lesson_url):
        if url is None:
            continue
        parsed = urlsplit(url)
        require(parsed.scheme == 'http' and parsed.hostname == '127.0.0.1' and parsed.port
                and not (parsed.path or parsed.query or parsed.fragment or parsed.username or parsed.password),
                "独立验收只允许连接本机的教学服务")
    return settings


@contextmanager
def classroom_platform(jars, *, model_url=None, model_name="ecnu-plus", lesson_url=None, embedding_model=None,
                       runner_url=None, code_token=None, document_token=None, mcp_url=None, mcp_token=None,
                       campus=None, postgres_bin=None, storage=None, probe=None, weather_url=None):
    fixtures = deployment_environment(model_url, lesson_url)
    if campus is not None:
        require(not (model_url or embedding_model or lesson_url), "校方验收不能混用其他模型端点")
    if storage:
        require(not postgres_bin, "对象和向量验收需要隔离容器")
        deployment_environment(storage.endpoint)
    if weather_url:
        require(weather_url == model_url and campus is None, '天气替身仅限隔离验收')
        deployment_environment(weather_url)
    if mcp_url:
        deployment_environment(mcp_url)
    if runner_url:
        deployment_environment(runner_url)
        require(code_token or document_token, "执行服务验收需要独立凭据")
    schemas = []
    for service in BUSINESS_SERVICES:
        with ZipFile(jars[service]) as package:
            schemas.append(package.read("BOOT-INF/classes/schema.sql"))
            if storage and service == "resource":
                schemas.append(package.read("BOOT-INF/classes/db/migration/optional/V20261215_pgvector.sql"))
    # 仅本机 PostgreSQL 的模拟验收可关闭共享配额。校方调用必须使用本轮独占 Redis。
    use_redis = not postgres_bin or campus is not None
    if use_redis:
        require_local_docker()
    common = production_env(secrets.token_hex(32))
    java = locate_java({key: value for key, value in common.items() if key.upper() in SYSTEM_ENV_KEYS})
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as stack:
        workdir = Path(stack.enter_context(TemporaryDirectory(prefix="release-classroom-", dir=cache)))
        schema = b"\n".join(schemas)
        database_fixture = postgres_instance(postgres_bin, schema) if postgres_bin else database(schema, vector=bool(storage))
        container, pg = stack.enter_context(database_fixture)
        pg_configs = prepare_database_roles(container, pg["SPRING_DATASOURCE_URL"])
        quota_redis, redis_config = stack.enter_context(redis()) if use_redis else (None, {})
        cache_config = ({"TASK_STUDENT_SNAPSHOT_MODE": "DATABASE", "MANAGEMENT_HEALTH_REDIS_ENABLED": "false",
                         "SPRING_DATA_REDIS_HOST": "127.0.0.1", "SPRING_DATA_REDIS_PORT": "0"}
                        if postgres_bin else redis_config)

        # 先保留本轮全部端口。分批并行启动降低 JVM 和 Spring 初始化的内存峰值。
        # 故障验收的第二个 Lab 与主实例共用测试数据库，额外管理端口只监听本机。
        services = (*SERVICES, "lab-peer") if probe else SERVICES
        reservations = (*services, "management") if probe else services
        sockets = {name: stack.enter_context(socket.socket()) for name in reservations}
        for reservation in sockets.values():
            reservation.bind(("127.0.0.1", 0))
        ports = {name: reservation.getsockname()[1] for name, reservation in sockets.items()}
        urls = {name: f"http://127.0.0.1:{port}" for name, port in ports.items()}
        discovery = discovery_config({name: urls[name] for name in BUSINESS_SERVICES})
        if probe:
            probe.bind(urls, common["JWT_SECRET"], container)
        for index in range(0, len(services), STARTUP_BATCH_SIZE):
            waiters = {}
            for name in services[index:index + STARTUP_BATCH_SIZE]:
                service = "lab" if name == "lab-peer" else name
                config = {
                    **common, **fixtures, **cache_config, **pg_configs.get(service, {}),
                    "SERVER_PORT": str(ports[name]), "SPRING_APPLICATION_JSON": discovery,
                }
                if name == "resource":
                    config.update(redis_config, WORKFLOW_MODEL_QUOTA_ENABLED="true" if quota_redis else "false")
                    if weather_url:
                        config.update(PRACTICE_WEATHER_URL=weather_url + "/v1/forecast")
                # 校方配置仅由显式的真实验收入口提供，不合入共享环境、临时文件或命令行。
                if campus is not None and name == "resource":
                    config.update(ECNU_API_KEY=campus.key, ECNU_CHAT_MODEL=campus.chat, KNOWLEDGE_SYNC_INTERVAL_MS="200")
                if storage and name == "resource":
                    config.update(WORKFLOW_STORAGE_ENDPOINT=storage.endpoint, WORKFLOW_STORAGE_BUCKET=storage.bucket,
                                  WORKFLOW_STORAGE_ACCESS_KEY=storage.access, WORKFLOW_STORAGE_SECRET_KEY=storage.secret,
                                  WORKFLOW_STORAGE_INTERVAL_MS="300")
                if model_url and name == "resource":
                    config.update(WORKFLOW_RERANK_MODEL="ecnu-rerank", WORKFLOW_MODEL_URL=model_url + "/v1",
                                  WORKFLOW_MODEL_NAME=model_name,
                                  KNOWLEDGE_SYNC_INTERVAL_MS="200")
                    if embedding_model:
                        config["WORKFLOW_EMBEDDING_MODEL"] = embedding_model
                if embedding_model and name == "lab":
                    config.update(WORKFLOW_KNOWLEDGE_TRIAL_ENABLED="true",
                                  WORKFLOW_KNOWLEDGE_TRIAL_EXPERIMENT_ENABLED="true")
                # 教学 HTTP 服务与模型服务独立配置，禁止把练习参数传给模型的同名路径。
                if lesson_url and name == "lab":
                    properties = json.loads(discovery)
                    properties["workflow"] = {"http": {"endpoints": {"demo": {
                        "method": "POST", "url": lesson_url + "/lesson",
                        "parameters": ["keyword"], "timeout-seconds": 3,
                    }}}}
                    config["SPRING_APPLICATION_JSON"] = json.dumps(properties)
                if mcp_url and name == "lab":
                    properties = json.loads(config["SPRING_APPLICATION_JSON"])
                    properties.setdefault("workflow", {})["mcp"] = {"tools": {"catalog": {
                        "url": mcp_url + "/mcp", "remote-name": "resolve_chapter", "description": "按关键词查询课程目录",
                        "inputs": {"keyword": "string"}, "token": mcp_token or "", "read-only": True,
                        "revision": "1", "timeout-seconds": 10,
                    }}}
                    config["SPRING_APPLICATION_JSON"] = json.dumps(properties)
                # 两种令牌分属不同服务，不能放在所有 JVM 的共享环境里。
                if runner_url and code_token and name == "lab":
                    config.update(WORKFLOW_SANDBOX_URL=runner_url, WORKFLOW_SANDBOX_TOKEN=code_token)
                if runner_url and document_token and name == "resource":
                    config.update(WORKFLOW_DOCUMENTS_URL=runner_url, WORKFLOW_DOCUMENTS_TOKEN=document_token)
                if probe and service == "lab":
                    probe.configure(config)
                    if name == "lab":
                        sockets["management"].close()
                        config.update(MANAGEMENT_SERVER_ADDRESS="127.0.0.1",
                                      MANAGEMENT_SERVER_PORT=str(ports["management"]),
                                      MANAGEMENT_ENDPOINT_WORKFLOWRUNS_ENABLED="true",
                                      MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE="health,workflowruns")
                sockets[name].close()
                waiters[name] = stack.enter_context(start_jar(java, name, jars[service], workdir, config))
            for service, wait_ready in waiters.items():
                require(wait_ready() == urls[service], f"{service} JAR 未在本轮指定端口就绪")
        gateway_url = urls["gateway"]
        health = request_json(gateway_url, "测试网关健康检查", "/actuator/health")
        require(health == {"status": "UP"}, "测试网关健康检查未就绪")
        teacher_headers, teacher_credentials = register_teacher(gateway_url, container)
        yield ClassroomPlatform(gateway_url, teacher_headers, teacher_credentials, container, quota_redis)
