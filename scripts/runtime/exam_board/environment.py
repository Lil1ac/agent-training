"""考试验证的独立 Spring 服务。传入专用回环数据库、Redis 与输出目录，不修改开发环境。"""
import argparse
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import time

import httpx
import psycopg

ROOT = Path(__file__).resolve().parents[3]
SERVICES = ROOT / "agent-training-backend/agent-training-service"
PORTS = {
    "gateway": 28480,
    "task": 28481,
    "execution": 28483,
    "user": 28486,
    "DATABASE": 28491,
    "TOP_CACHE": 28492,
    "ZSET": 28493,
}


def url(port):
    return f"http://127.0.0.1:{port}"


def workdir():
    path = Path(os.environ["EXAM_BENCH_DIR"]).resolve()
    path.mkdir(exist_ok=True, parents=True)
    return path


def connect():
    conn = psycopg.connect(os.environ["EXAM_BENCH_DSN"], autocommit=True)
    if conn.info.host != "127.0.0.1" or conn.info.dbname != "exam_bench":
        conn.close()
        raise ValueError("需要回环地址上的独立 exam_bench 数据库")
    return conn


def state():
    return json.loads((workdir() / "environment.json").read_text())


def start(names):
    file = workdir() / "environment.json"
    cfg = state() if file.exists() else {"secret": secrets.token_hex(32), "pids": {}}
    clients = {
        "taskClient": 28481,
        "examClient": 28481,
        "executionClient": 28483,
        "taskAuthoringClient": 28491,
        "auditClient": 28486,
        "knowledgeAccessClient": 28488,
        "difyAdminClient": 28488,
        "platformModelClient": 28488,
    }
    with connect() as db:
        for service in [] if names == ["gateway"] else ["task", "lab", "execution", "user"]:
            db.execute(
                (SERVICES / f"service-{service}/src/main/resources/schema.sql").read_text(
                    encoding="utf-8-sig"
                )
            )
        env = dict(
            os.environ,
            SPRING_PROFILES_ACTIVE="verification",
            SPRING_CLOUD_NACOS_CONFIG_ENABLED="false",
            SPRING_CLOUD_NACOS_DISCOVERY_ENABLED="false",
            SPRING_CLOUD_DISCOVERY_ENABLED="false",
            SPRING_DATASOURCE_URL=f"jdbc:postgresql://127.0.0.1:{db.info.port}/exam_bench",
            SPRING_DATASOURCE_USERNAME=db.info.user,
            SPRING_DATASOURCE_PASSWORD=db.info.password,
            SPRING_DATA_REDIS_HOST="127.0.0.1",
            SPRING_DATA_REDIS_PORT=os.environ["EXAM_BENCH_REDIS_PORT"],
            SPRING_DATA_REDIS_TIMEOUT="300ms",
            SPRING_DATA_REDIS_CONNECT_TIMEOUT="300ms",
            SPRING_SQL_INIT_MODE="never",
            SERVER_ADDRESS="127.0.0.1",
            JWT_SECRET=cfg["secret"],
            DIFY_AUTH_EMAIL="unused@example.test",
            DIFY_AUTH_PASSWORD="unused",
            DIFY_CONSOLE_URL=url(9),
            DIFY_API_URL=url(9),
            SPRING_JMX_ENABLED="false",
        )
    env["SPRING_APPLICATION_JSON"] = json.dumps(
        {
            "spring.cloud.openfeign.client.config": {
                name: {"url": url(port)} for name, port in clients.items()
            },
            "shui-shan.base-url": url(9),
            "shui-shan.frontend-url": url(28517) + "/agent/",
            "spring.data.redis.repositories.enabled": False,
        }
    )
    for name in names:
        service = name if name in ("task", "execution", "user", "gateway") else "lab"
        process_env = env
        if name == "gateway":
            # 保留网关原有路由和 JWT 过滤器，仅用静态地址代替 Nacos 服务发现。
            cfg_json = json.loads(env["SPRING_APPLICATION_JSON"])
            cfg_json["spring.cloud.discovery.client.simple.instances"] = {
                "agent-service-" + key: [{"uri": url(PORTS["DATABASE" if key == "lab" else key])}]
                for key in ["task", "execution", "user", "lab"]
            }
            process_env = dict(
                env, SPRING_CLOUD_DISCOVERY_ENABLED="true", SPRING_APPLICATION_JSON=json.dumps(cfg_json)
            )
        jar = SERVICES / f"service-{service}/target/service-{service}-0.0.1-SNAPSHOT.jar"
        # 独立副本避免 Windows 的运行中文件句柄阻止随后的 Maven 打包。
        local_jar = workdir() / f"{name}.jar"
        shutil.copy2(jar, local_jar)
        with (workdir() / f"{name}.log").open("w", encoding="utf-8") as log:
            proc = subprocess.Popen(
                [
                    os.environ.get("EXAM_BENCH_JAVA", "java"),
                    "-Dfile.encoding=UTF-8",
                    "-Xms96m",
                    "-Xmx320m",
                    "-XX:ActiveProcessorCount=4",
                    "-jar",
                    str(local_jar),
                    f"--server.port={PORTS[name]}",
                    f'--exam.board.mode={name if service=="lab" else "DATABASE"}',
                    "--management.endpoints.web.exposure.include=health,metrics",
                    "--logging.level.root=WARN",
                ],
                env=process_env,
                stdout=log,
                stderr=subprocess.STDOUT,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
            cfg["pids"][name] = proc.pid
        print(f"{name} {PORTS[name]} pid={proc.pid}", flush=True)
    file.write_text(json.dumps(cfg), encoding="utf-8")
    for name in names:
        for i in range(90):
            try:
                httpx.get(url(PORTS[name]) + "/api/lab/exams", timeout=1, trust_env=False)
                break
            except httpx.HTTPError:
                time.sleep(1)
        else:
            raise RuntimeError(f"{name} 未启动，参见 {workdir()/name}.log")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("services", nargs="+", choices=list(PORTS))
    start(parser.parse_args().services)
