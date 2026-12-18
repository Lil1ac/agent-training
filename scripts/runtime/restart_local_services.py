"""Windows 本地服务协调升级。先备份进程环境和 JAR，失败时用旧包恢复。

仅用于本仓库已启动的本地服务；备份中的 private 文件含凭据，不可提交。
"""
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import time

import psutil
from local_deployment import ROOT, CACHE, sql
from service_environment import scoped_environment

STATE = CACHE / "services.json"
PORTS = {"gateway": 8080, "task": 8081, "execution": 8083,
         "lab": 8084, "user": 8086, "resource": 8088, "frontend": 5173}


def prepare():
    assert not STATE.exists(), "Existing deployment state must be reviewed before replacing it"
    folder = CACHE / "services-before"
    folder.mkdir(parents=True, exist_ok=True)
    listeners = {c.laddr.port: c.pid for c in psutil.net_connections(kind="tcp") if c.status == "LISTEN"}
    state = {}
    for name, port in PORTS.items():
        proc = psutil.Process(listeners[port])
        cwd = Path(proc.cwd()).resolve()
        assert cwd.is_relative_to(ROOT), f"Unexpected working directory for {name}"
        command = proc.cmdline()
        item = {"pid": proc.pid, "created": proc.create_time(), "cwd": str(cwd),
                "command": command, "java": proc.exe(), "port": port}
        if name != "frontend":
            index = command.index("-jar") + 1
            jar = (cwd / command[index]).resolve()
            assert jar.name == f"service-{name}-0.0.1-SNAPSHOT.jar" and jar.is_relative_to(ROOT)
            backup = folder / jar.name
            shutil.copy2(jar, backup)
            item.update(jar=str(jar), backup=str(backup), jar_arg=index)
        else:
            assert "node_modules/vite/bin/vite.js" in command
        (folder / f"{name}.env.private.json").write_text(json.dumps(proc.environ()), encoding="utf-8")
        state[name] = item
    STATE.write_text(json.dumps(state, indent=2), encoding="utf-8")
    print("Saved rollback artifacts and original environment for", ", ".join(state))


def env_file():
    values = {}
    for line in (ROOT / ".env").read_text(encoding="utf-8-sig").splitlines():
        if not line or line.lstrip().startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        if key.strip().upper().startswith("ECNU_"):
            key, value = key.strip(), value.partition("#")[0].strip().strip("'\"")
        values[key] = value
    return values


def stop(item):
    proc = psutil.Process(item.get("new_pid", item["pid"]))
    assert proc.create_time() == item.get("new_created", item["created"]), "PID was reused"
    assert Path(proc.cwd()).resolve().is_relative_to(ROOT), "Process moved outside this workspace"
    # Windows 无 POSIX SIGTERM；仅在确认无活动运行单后，结束已核实的本地 JVM。
    proc.terminate()
    proc.wait(timeout=30)


def launch(name, item, rollback=False):
    # 统一切换后每个服务有独立数据库账号；不能在重启时再被根 .env 的共享账号覆盖。
    configured = item.get("environment_file") if not rollback else None
    path = Path(configured) if configured else CACHE / f"services-before/{name}.env.private.json"
    assert path.resolve().is_relative_to(ROOT), "Service environment must stay inside workspace"
    env = json.loads(path.read_text(encoding="utf-8"))
    if not rollback and not configured:
        env.update(env_file())
    env = scoped_environment(name, env)
    command = list(item["command"])
    command[0] = item["java"]
    if name != "frontend":
        command[item["jar_arg"]] = item["backup"] if rollback else item["jar"]
    with (CACHE / f"{name}.log").open("w", encoding="utf-8") as log:
        proc = subprocess.Popen(command, cwd=item["cwd"], env=env, stdout=log, stderr=subprocess.STDOUT,
                                creationflags=subprocess.CREATE_NO_WINDOW | subprocess.DETACHED_PROCESS)
    item.update(new_pid=proc.pid, new_created=psutil.Process(proc.pid).create_time(), rollback=rollback)
    STATE.write_text(json.dumps(state, indent=2), encoding="utf-8")
    print(f"Started {name}: PID={proc.pid}; rollback={rollback}", flush=True)


def wait_ports():
    deadline = time.monotonic() + 90
    for item in state.values():
        while True:
            try:
                with socket.create_connection(("127.0.0.1", item["port"]), timeout=1):
                    break
            except OSError:
                if time.monotonic() > deadline:
                    raise TimeoutError(f"Service not listening on {item['port']}; inspect local log")
                time.sleep(.5)
    print("All seven local service ports are listening", flush=True)


def wait_started(name, item):
    """监听端口可能早于 Nacos 注册；同时确认 Spring 启动完成，防止假就绪。"""
    deadline = time.monotonic() + 90
    while time.monotonic() < deadline:
        if not psutil.pid_exists(item["new_pid"]):
            raise RuntimeError(f"{name} exited during startup; inspect local log")
        log = (CACHE / f"{name}.log").read_text(encoding="utf-8", errors="replace")
        marker = "Local:" if name == "frontend" else "Started "
        if marker in log:
            with socket.create_connection(("127.0.0.1", item["port"]), timeout=1):
                return
        time.sleep(.5)
    raise TimeoutError(f"{name} startup did not complete")


def restart():
    assert sql("SELECT count(*) FROM lab_workflow_run WHERE status='RUNNING'") == "0", "Active run exists"
    for item in state.values():
        stop(item)
    with (CACHE / "backend-package.log").open("w", encoding="utf-8") as log:
        result = subprocess.run([shutil.which("mvn.cmd"), "-o", "package", "-DskipTests"],
                                cwd=ROOT / "agent-training-backend", stdout=log, stderr=subprocess.STDOUT)
    for name in ["user", "task", "execution", "resource", "lab", "gateway", "frontend"]:
        launch(name, state[name], rollback=result.returncode != 0)
        wait_started(name, state[name])
    wait_ports()
    if result.returncode:
        raise RuntimeError("Build failed; previous service artifacts were restarted")


def restart_current():
    """重启登记的已验收产物，保留每个服务的独立环境，不重新编译或切换版本。"""
    assert sql("SELECT count(*) FROM lab_workflow_run WHERE status IN ('RUNNING','QUEUED','CLAIMED') "
               "OR audit_payload IS NOT NULL") == "0", "Active or pending runs/audits exist"
    # 先核对全部进程身份和配置，再停止入口，避免中途发现 PID 已复用。
    for item in state.values():
        proc = psutil.Process(item.get("new_pid", item["pid"]))
        assert proc.create_time() == item.get("new_created", item["created"]), "PID was reused"
        assert Path(proc.cwd()).resolve().is_relative_to(ROOT)
        if item.get("environment_file"):
            path = Path(item["environment_file"]).resolve()
            assert path.is_relative_to(ROOT) and path.is_file()
    for name in ["frontend", "gateway", "lab", "resource", "task", "execution", "user"]:
        stop(state[name])
    for name in ["user", "task", "execution", "resource", "lab", "gateway", "frontend"]:
        launch(name, state[name])
        wait_started(name, state[name])
    wait_ports()


if __name__ == "__main__":
    command = sys.argv[1] if len(sys.argv) > 1 else ""
    state = json.loads(STATE.read_text()) if STATE.exists() else {}
    if command == "prepare":
        prepare()
    elif command == "restart":
        restart()
    elif command == "restart-current":
        restart_current()
    elif command == "rollback":
        assert sql("SELECT count(*) FROM lab_workflow_run WHERE status='RUNNING'") == "0"
        for name, item in state.items():
            stop(item)
            launch(name, item, rollback=True)
        wait_ports()
    elif command == "recover":
        # 只重启此次部署已记录、且已经退出的实例；不干扰仍然运行的服务。
        for name in ["user", "task", "execution", "resource", "lab", "gateway", "frontend"]:
            item = state[name]
            if not psutil.pid_exists(item["new_pid"]):
                launch(name, item)
                wait_started(name, item)
        wait_ports()
    else:
        raise SystemExit("Usage: python scripts/runtime/restart_local_services.py prepare|restart|restart-current|recover|rollback")
