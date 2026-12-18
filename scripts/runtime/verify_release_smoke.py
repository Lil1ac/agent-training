"""用打包后的 Gateway 和 User JAR 验证本地注册、登录和权限。"""

import argparse
from contextlib import contextmanager
import json
import os
from pathlib import Path
from queue import Empty, Queue
import re
import secrets
import subprocess
import sys
from tempfile import TemporaryDirectory
from threading import Thread
import time
from urllib.error import HTTPError
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener
from uuid import UUID, uuid4
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
POSTGRES_IMAGE = "postgres:15"
VECTOR_IMAGE = "pgvector/pgvector:0.8.1-pg15@sha256:94aee7e88f98125114657cab98e28c5dfa8dd517a6bf83fd98b503439f1e3de6"
# 只继承 JVM 所需的系统参数，避免加载日常数据库、Nacos 或 SSO 配置。
SYSTEM_ENV_KEYS = {"PATH", "SYSTEMROOT", "WINDIR", "HOME", "USERPROFILE", "TEMP", "TMP", "TMPDIR"}
STARTUP_REASONS = (
    (re.compile(rb"(?i)could not (reserve|commit) .*memory|could not reserve enough space|"
                rb"insufficient memory for the java runtime|native memory allocation .*failed|"
                rb"paging file is too small"), "JVM 无法预留或提交内存"),
    (re.compile(rb"(?i)unable to create (native thread|new native thread)|"
                rb"cannot create .*thread|pthread_create failed"), "JVM 线程创建失败"),
    (re.compile(rb"(?i)OutOfMemoryError"), "OutOfMemoryError"),
    (re.compile(rb"(?i)address already in use|port \d+ was already in use|PortInUseException|BindException"),
     "端口绑定失败"),
)
STARTUP_EXCEPTION = re.compile(
    rb"\b(BeanCreationException|BeanInstantiationException|BeanDefinitionStoreException|"
    rb"UnsatisfiedDependencyException|PSQLException|SQLException|SQLTransientConnectionException|"
    rb"CannotGetJdbcConnectionException|PoolInitializationException|NoClassDefFoundError|"
    rb"ClassNotFoundException|IllegalStateException)\b"
)
MISSING_PROPERTY = re.compile(rb"Could not resolve placeholder '([\w.-]{1,100})'")


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def docker(*args, input_bytes=None, env=None, check=True):
    result = subprocess.run(
        ["docker", *args], input=input_bytes, capture_output=True, env=env, timeout=30,
    )
    if check:
        # 不回显 Docker 原始日志或环境变量，失败只报告步骤和退出码。
        require(result.returncode == 0, f"Docker {args[0]} 失败（退出码 {result.returncode}）")
    return result


def require_local_docker():
    endpoint = os.environ.get("DOCKER_HOST")
    if os.environ.get("DOCKER_CONTEXT") or not endpoint:
        endpoint = docker("context", "inspect", "--format", "{{.Endpoints.docker.Host}}").stdout.decode().strip()
    require(endpoint.startswith(("unix://", "npipe://")), "请使用本机 Docker socket")


def locate_java(system_env):
    settings = subprocess.run(
        ["java", "-XshowSettings:properties", "-version"], env=system_env,
        capture_output=True, text=True, errors="replace", timeout=10, check=True,
    )
    home = re.search(r"^\s*java\.home\s*=\s*(.+)$", settings.stderr, re.MULTILINE)
    require(home is not None, "无法确定 Java 安装目录")
    # 一些 Windows PATH 启动器会派生真正的 JVM；直接启动 JVM 才能可靠清理。
    executable = Path(home.group(1).strip()) / "bin" / ("java.exe" if os.name == "nt" else "java")
    require(executable.is_file(), "Java 安装目录中缺少运行程序")
    return executable


def jar_path(backend, name):
    target = Path(backend).resolve() / "agent-training-service" / f"service-{name}" / "target"
    matches = [path for path in target.glob(f"service-{name}-*.jar") if path.is_file()]
    require(len(matches) == 1, f"{name} 需要唯一发布 JAR，请检查打包目录")
    return matches[0]


def production_env(jwt_secret):
    return {
        **{key: value for key, value in os.environ.items() if key.upper() in SYSTEM_ENV_KEYS},
        "JWT_SECRET": jwt_secret,
        "SPRING_PROFILES_ACTIVE": "prod",
        "SERVER_ADDRESS": "127.0.0.1",
        "SERVER_PORT": "0",
        "SPRING_CLOUD_NACOS_CONFIG_ENABLED": "false",
        "SPRING_CLOUD_NACOS_DISCOVERY_ENABLED": "false",
        "SPRING_CLOUD_SERVICE_REGISTRY_AUTO_REGISTRATION_ENABLED": "false",
        "SPRING_SQL_INIT_MODE": "never",
    }


def discovery_config(services):
    instances = {f"agent-service-{name}": [{"uri": url}] for name, url in services.items()}
    return json.dumps({"spring": {"cloud": {"discovery": {"client": {"simple": {"instances": instances}}}}}})


def docker_loopback_address(name, container_port):
    address = docker("port", name, f"{container_port}/tcp").stdout.decode().strip()
    host, port = address.rsplit(":", 1)
    require(host == "127.0.0.1" and port.isdecimal(), "测试容器映射必须使用本机回环地址")
    return address


def database_sql(name, sql):
    return docker(
        "exec", "-i", name, "psql", "-X", "-q", "-A", "-t", "-U", "postgres", "-d", "verification",
        "-v", "ON_ERROR_STOP=1", "-f", "-", input_bytes=sql,
    ).stdout.decode().strip()


def _remove_owned_container(name):
    # Docker 客户端超时后守护进程可能已删除容器。仅重复删除本轮随机命名的同一资源。
    for attempt in range(2):
        try:
            result = docker("rm", "--force", "--volumes", name, check=False)
        except subprocess.TimeoutExpired:
            if attempt == 0:
                continue
            raise RuntimeError(f"临时 Docker 容器清理超时，请检查 {name}") from None
        absent = "no such container" in result.stderr.decode("utf-8", errors="replace").casefold()
        require(result.returncode == 0 or absent, f"临时 Docker 容器清理失败：{name}")
        return


@contextmanager
def owned_container(name):
    # 在发出创建命令前登记，客户端超时或中断也要尝试清理已建立的容器。
    try:
        yield
    except BaseException:
        # 保留首次验收异常及中断，单独报告需要核对的资源，避免打印 Docker 参数或环境。
        try:
            _remove_owned_container(name)
        except Exception:
            print(f"未确认临时 Docker 容器已清理，请检查 {name}", file=sys.stderr)
        raise
    else:
        _remove_owned_container(name)


@contextmanager
def database(schema, *, vector=False):
    image = VECTOR_IMAGE if vector else POSTGRES_IMAGE
    name = f"agent-release-smoke-{uuid4().hex}"
    password = secrets.token_hex(24)
    with owned_container(name):
        started = docker(
            "run", "--detach", "--pull=never", "--name", name,
            "--publish", "127.0.0.1::5432",
            "--tmpfs", "/var/lib/postgresql/data",
            "--env", "POSTGRES_DB=verification", "--env", "POSTGRES_PASSWORD", image,
            env={**os.environ, "POSTGRES_PASSWORD": password}, check=False,
        )
        require(started.returncode == 0, f"隔离 PostgreSQL 无法创建，请确认本机 Docker 中已有 {image}")
        deadline = time.monotonic() + 45
        while docker("exec", name, "pg_isready", "-h", "127.0.0.1", "-d", "verification",
                     "-U", "postgres", check=False).returncode:
            require(time.monotonic() < deadline, "隔离 PostgreSQL 启动超时")
            time.sleep(0.25)
        database_sql(name, schema)
        address = docker_loopback_address(name, 5432)
        yield name, {
            "SPRING_DATASOURCE_URL": f"jdbc:postgresql://{address}/verification",
            "SPRING_DATASOURCE_USERNAME": "postgres",
            "SPRING_DATASOURCE_PASSWORD": password,
        }


@contextmanager
def start_jar(java, name, jar, workdir, env):
    # 六个服务、容器和浏览器同时驻留时，限制本机验收进程的堆外开销，生产启动命令不受影响。
    memory = ["-Xms32m", "-Xmx192m"]
    if os.environ.get("TRAINING_VERIFY_COMPACT") == "1":
        memory = ["-Xms16m", "-Xmx144m", "-Xss512k", "-XX:CompressedClassSpaceSize=112m",
                  "-XX:ReservedCodeCacheSize=40m", "-XX:MaxDirectMemorySize=48m",
                  "-Dio.netty.allocator.numDirectArenas=1", "-Dio.netty.allocator.numHeapArenas=1",
                  "-Dserver.tomcat.threads.min-spare=2", "-Dspring.datasource.hikari.minimum-idle=1"]
    process = subprocess.Popen(
        [str(java), *memory, "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1",
         "-XX:ActiveProcessorCount=2",
         "-Dfile.encoding=UTF-8", "-jar", str(jar)],
        cwd=workdir, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
        creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
    )
    ready = Queue()
    deadline = time.monotonic() + 90

    def consume_startup():
        port_pattern = re.compile(rb"(?:Tomcat|Netty) started on port (\d+)")
        started_pattern = re.compile(rb"Started [A-Za-z]+Application in ")
        port = None
        reasons = set()
        with process.stdout as stream:
            for line in stream:
                match = port_pattern.search(line)
                # 管理端口可能在业务端口之后启动，不能将其作为业务服务地址。
                if match and (env.get("SERVER_PORT") in (None, "0", match.group(1).decode())):
                    port = match.group(1).decode()
                if port and started_pattern.search(line):
                    ready.put((port, ""))
                    # 就绪后只负责排空管道，常规请求日志无需参与启动诊断。
                    for _ in stream:
                        pass
                    return
                # 只保留预定义的原因、异常类型及配置名，不输出异常原文和参数。
                reasons.update(reason for pattern, reason in STARTUP_REASONS if pattern.search(line))
                reasons.update(match.decode() for match in STARTUP_EXCEPTION.findall(line))
                match = MISSING_PROPERTY.search(line)
                if match:
                    reasons.add(f"缺少配置项 {match.group(1).decode()}")
            ready.put((None, "，".join(sorted(reasons)) or "无已知启动错误特征"))

    def await_ready():
        try:
            port, error = ready.get(timeout=max(0, deadline - time.monotonic()))
        except Empty as error:
            raise RuntimeError(f"{name} JAR 启动超时") from error
        if port is None:
            try:
                code = process.wait(timeout=1)
            except subprocess.TimeoutExpired:
                code = "尚未退出"
            raise RuntimeError(f"{name} JAR 未就绪（退出码 {code}）：{error}")
        return f"http://127.0.0.1:{port}"

    # 持续消费进程输出以免阻塞 JVM，也避免在 Windows 持有日志文件句柄。
    reader = Thread(target=consume_startup, daemon=True)
    try:
        reader.start()
        yield await_ready
    finally:
        if process.poll() is None:
            process.terminate()
            try:
                process.wait(10)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()
        if reader.ident is not None:
            reader.join(timeout=5)


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def request_json(base, name, path, expected=200, body=None, token=None):
    client = build_opener(ProxyHandler({}), NoRedirect())
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = json.dumps(body).encode() if body is not None else None
    request = Request(base + path, data=data, headers=headers)
    try:
        with client.open(request, timeout=10) as response:
            code = response.status
            payload = json.load(response) if code == expected == 200 else None
    except HTTPError as response:
        code = response.code
        response.close()
        payload = None
    require(code == expected, f"{name} HTTP {code}，预期 {expected}")
    return payload


def response_data(response):
    require(isinstance(response, dict) and response.get("code") == 200
            and isinstance(response.get("data"), dict), "业务响应结构不符")
    return response["data"]


def verify_gateway(base):
    checks = {}

    def call(name, path, expected=200, **kwargs):
        payload = request_json(base, name, path, expected, **kwargs)
        checks[name] = expected
        return payload

    health = call("gateway_health", "/actuator/health")
    require(health == {"status": "UP"}, "Gateway 健康检查未就绪，或公开了组件详情")
    credentials = {"username": f"release_smoke_{uuid4().hex[:12]}", "password": secrets.token_hex(20)}
    users_url = "/agent/api/users"
    registered = response_data(call("register", users_url + "/register", body=credentials))
    require(registered.get("username") == credentials["username"] and registered.get("role") == "student"
            and not registered.get("password"), "注册返回的账号、角色或脱敏字段不符")
    user_id = str(UUID(registered["id"]))
    login = response_data(call("login", users_url + "/login", body=credentials))
    token = login.get("token")
    require(login.get("userId") == user_id and token and login.get("refreshToken"), "登录响应缺少正确的账号或令牌")

    call("anonymous_profile", f"{users_url}/{user_id}", expected=401)
    profile = response_data(call("own_profile", f"{users_url}/{user_id}", token=token))
    require(profile.get("id") == user_id and profile.get("role") == "student" and not profile.get("password"),
            "本人资料响应不符")
    call("student_teacher_list", users_url, expected=403, token=token)
    return checks


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--backend", type=Path, default=ROOT / "agent-training-backend",
                        help="Maven verify 后的后端目录")
    args = parser.parse_args()

    user_jar = jar_path(args.backend, "user")
    gateway_jar = jar_path(args.backend, "gateway")
    with ZipFile(user_jar) as package:
        schema = package.read("BOOT-INF/classes/schema.sql")
    require_local_docker()
    common_config = production_env(secrets.token_hex(32))
    java = locate_java({key: value for key, value in common_config.items() if key.upper() in SYSTEM_ENV_KEYS})
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with TemporaryDirectory(prefix="release-smoke-", dir=cache) as directory, database(schema) as (_, pg):
        workdir = Path(directory)
        user_config = {
            **common_config, **pg,
            "SHUI_SHAN_BASE_URL": "http://127.0.0.1:9",
            "SHUI_SHAN_FRONTEND_URL": "http://127.0.0.1:9/agent/",
        }
        with start_jar(java, "user", user_jar, workdir, user_config) as user_ready:
            # 只提供服务发现地址，继续走包内现有 Gateway 路由和过滤器。
            gateway_config = {**common_config, "SPRING_APPLICATION_JSON": discovery_config({"user": user_ready()})}
            with start_jar(java, "gateway", gateway_jar, workdir, gateway_config) as gateway_ready:
                checks = verify_gateway(gateway_ready())
    print(json.dumps({"passed": True, "checks": checks}))


if __name__ == "__main__":
    try:
        main()
    except RuntimeError as error:
        print(f"发布包冒烟失败 | {error}", file=sys.stderr)
        sys.exit(1)
