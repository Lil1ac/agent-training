"""只负责固定镜像和短生命周期容器。任何学生代码都不会交给宿主的解释器或命令行。"""

from dataclasses import dataclass
import json
import math
import re
import subprocess
from threading import Event, Thread
from time import monotonic
from uuid import uuid4

PYTHON = "python@sha256:44cf1793efa7c7a476bb0f2cff81443f4a072c90c1cb127e2924933daa3e8c64"
NODE = "node@sha256:bb1bfa8eeb0ecbb463fc52f1b689d147b73f53cc57ab6cf0d22eb27504e27070"
LANGUAGES = {"python3", "javascript"}
DOCUMENTS = {"pdf", "docx", "png", "jpeg"}
CODE_LIMIT = 128 * 1024
FILE_LIMIT = 10 * 1024 * 1024

# 固定引导程序也只在容器中使用。stdout 仅用于结果，用户打印不会进入宿主日志。
PYTHON_MAIN = """
import sys, json, contextlib
payload = json.loads(sys.stdin.buffer.read().decode('utf8'))
scope = {'__name__': 'solution'}
def fail(status, line=None):
    if isinstance(line, int):
        sys.__stdout__.write(str(line))
    raise SystemExit(status)
try:
    program = compile(payload['code'], '<student>', 'exec')
except SyntaxError as error:
    fail(65, error.lineno)
with contextlib.redirect_stdout(sys.stderr):
    try:
        exec(program, scope)
        if not callable(scope.get('main')):
            fail(66)
        result = scope['main'](payload['inputs'])
    except Exception as error:
        line, frame = None, error.__traceback__
        while frame:
            if frame.tb_frame.f_code.co_filename == '<student>':
                line = frame.tb_lineno
            frame = frame.tb_next
        fail(67, line)
try:
    sys.stdout.buffer.write(json.dumps(result, allow_nan=False, ensure_ascii=False).encode('utf8'))
except (ValueError, TypeError, RecursionError):
    fail(68)
"""
NODE_MAIN = r"""
const req = JSON.parse(require('fs').readFileSync(0, 'utf8'));
const write = process.stdout.write.bind(process.stdout);
console.log = console.info = console.debug = () => {};
function fail(status, error) {
    const match = typeof error?.stack === 'string' && error.stack.match(/(?:^|[ (])student\.js:(\d+)/m);
    if (match) write(match[1]);
    process.exitCode = status;
}
async function execute() {
    let load;
    try {
        // 使用固定的文件名和行偏移定位源码。隔离由外部一次性容器提供。
        load = require('node:vm').compileFunction(
            '"use strict";\n' + req.code + '\n;return typeof main === "function" ? main : null;',
            ['inputs'], {filename: 'student.js', lineOffset: -1});
    } catch (error) { return fail(65, error); }
    let result;
    try {
        const main = load(req.inputs);
        if (typeof main !== 'function') return fail(66);
        result = await main(req.inputs);
    } catch (error) { return fail(67, error); }
    try { write(JSON.stringify(result)); }
    catch { fail(68); }
}
execute().catch(() => fail(67));
"""


class JobError(Exception):
    def __init__(self, reason, line=None):
        self.reason = reason
        self.line = line
        super().__init__(reason)


def script_error(status, output):
    # 退出码和输出均不可信，只能选择固定的脚本错误提示，不能改变服务状态或触发重试。
    reason = {65: "syntax_error", 66: "missing_entry", 67: "script_failed", 68: "invalid_output"}.get(status)
    if status in (65, 67) and re.fullmatch(rb"[1-9][0-9]{0,4}", output) and int(output) <= 16384:
        return JobError(reason, int(output))
    return JobError(reason or "script_failed")


def load_json(raw):
    def unique(pairs):
        if len(pairs) != len(dict(pairs)):
            raise ValueError("duplicate key")
        return dict(pairs)

    def finite(number):
        value = float(number)
        if not math.isfinite(value):
            raise ValueError("non-finite")
        return value

    try:
        value = json.loads(raw.decode("utf8"), object_pairs_hook=unique, parse_float=finite, parse_constant=finite)
        if not isinstance(value, dict):
            raise ValueError("object required")
        # 拒绝未配对代理字符，避免宿主和客户端对同一结果有不同解释。
        json.dumps(value, ensure_ascii=False, allow_nan=False).encode("utf8")
        return value
    except (ValueError, TypeError, RecursionError, OverflowError) as error:
        raise JobError("invalid_output") from error


def payload(kind, raw):
    if kind in DOCUMENTS and 0 < len(raw) <= FILE_LIMIT:
        return raw
    if kind in LANGUAGES and 0 < len(raw) <= CODE_LIMIT:
        try:
            value = load_json(raw)
            if set(value) == {"code", "inputs"} and isinstance(value["code"], str) and 0 < len(value["code"]) <= 16384 \
                    and isinstance(value["inputs"], dict) and len(value["inputs"]) <= 16:
                return raw
        except JobError:
            pass
    raise JobError("invalid_request")


@dataclass(frozen=True)
class Plan:
    command: list[str]
    seconds: int
    output: int


def plan(kind, name, images, runtime):
    if kind not in LANGUAGES | DOCUMENTS or runtime not in {"", "runsc"}:
        raise JobError("not_enabled")
    document = kind in DOCUMENTS
    memory, seconds, tmp = ("640m", 60, "128m") if document else ("128m", 8, "12m")
    common = [
        "docker", "create", "--rm", "--pull=never", "--init", "-i", "--name=" + name,
        "--network=none", "--read-only", "--user=65534:65534", "--cap-drop=ALL",
        "--security-opt=no-new-privileges", "--log-driver=none", "--ipc=none", "--pids-limit=32",
        "--memory=" + memory, "--memory-swap=" + memory, "--cpus=1", "--ulimit=nofile=96:96",
        "--ulimit=core=0:0", "--ulimit=cpu=" + str(seconds) + ":" + str(seconds),
        "--tmpfs=/tmp:rw,nosuid,nodev,noexec,mode=1777,size=" + tmp, "--workdir=/tmp",
    ]
    # Docker 客户端可能自动注入本机代理，显式清空，避免把代理认证信息暴露给脚本。
    for key in ("HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "FTP_PROXY", "NO_PROXY"):
        common.extend(["--env=" + key + "=", "--env=" + key.lower() + "="])
    if runtime:
        common.append("--runtime=" + runtime)
    if kind == "python3":
        command = [PYTHON, "python", "-I", "-S", "-B", "-c", PYTHON_MAIN]
    elif kind == "javascript":
        command = [NODE, "node", "--max-old-space-size=64", "-e", NODE_MAIN]
    else:
        # 只接受部署者预构建的镜像 ID，无标签漂移。解析代码已打入镜像。
        image = images.get("document", "")
        if not re.fullmatch("sha256:[a-f0-9]{64}", image):
            raise JobError("not_enabled")
        command = [image, "/usr/bin/python3", "-I", "-B", "/app/document.py", kind]
    # 外部服务意外退出时，容器内仍有独立的墙钟时限。宿主侧的时限还包括创建开销。
    command[1:1] = ["timeout", "-s", "KILL", str(seconds)]
    return Plan(common + command, seconds, 1536 * 1024 if document else 64 * 1024)


class Executor:
    def __init__(self, instance, images, runtime):
        if not re.fullmatch("[a-z0-9-]{1,50}", instance):
            raise ValueError("请为执行服务指定固定且不重复的实例名")
        self.label = "training.runner=" + instance
        self.images = images
        self.runtime = runtime
        self.quarantined = Event()

    def _containers(self):
        try:
            result = subprocess.check_output(["docker", "ps", "-aq", "--no-trunc", "--filter", "label=" + self.label],
                                             stderr=subprocess.DEVNULL, timeout=10)
            return [x for x in result.decode("ascii").split() if re.fullmatch("[0-9a-f]{12,64}", x)]
        except (OSError, subprocess.SubprocessError) as error:
            raise JobError("executor_unavailable") from error

    def _remove(self, container):
        try:
            result = subprocess.run(["docker", "rm", "-f", container], stdin=subprocess.DEVNULL,
                                    stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=7)
            # 正常退出会触发 --rm。命令失败时只在确定容器不存在后才能释放本实例的执行额度。
            if result.returncode and container in self._containers():
                raise JobError("cleanup_uncertain")
        except (OSError, subprocess.SubprocessError, JobError) as error:
            self.quarantined.set()
            raise JobError("cleanup_uncertain") from error

    def recover(self):
        # 只在本实例监听端口成功且尚未接收请求时回收，运维为每个实例配置不同的固定标识。
        for container in self._containers():
            self._remove(container)
        if self._containers():
            raise JobError("cleanup_uncertain")
        self.quarantined.clear()

    def run(self, kind, raw, disconnected=lambda: False):
        if self.quarantined.is_set():
            raise JobError("executor_unavailable")
        name = "training-job-" + uuid4().hex
        job = plan(kind, name, self.images, self.runtime)
        command = job.command[:2] + ["--label=" + self.label] + job.command[2:]
        deadline = monotonic() + job.seconds
        # 创建与启动分离，拿到确定的容器 ID 后才发送工作负载。创建超时的容器也不会自行运行代码。
        try:
            cid = subprocess.check_output(command, stdin=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                                          timeout=min(10, job.seconds)).decode("ascii").strip()
            if not re.fullmatch("[0-9a-f]{64}", cid):
                raise ValueError()
        except (subprocess.TimeoutExpired, ValueError) as error:
            self.quarantined.set()
            raise JobError("cleanup_uncertain") from error
        except (OSError, subprocess.CalledProcessError) as error:
            raise JobError("executor_unavailable") from error
        try:
            if disconnected():
                raise JobError("disconnected")
            if monotonic() >= deadline:
                raise JobError("deadline")
            return self._execute(kind, job, cid, raw, deadline, disconnected)
        finally:
            self._remove(cid)

    @staticmethod
    def _execute(kind, job, cid, raw, deadline, disconnected):
        try:
            child = subprocess.Popen(["docker", "start", "-a", "-i", cid], stdin=subprocess.PIPE,
                                     stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, bufsize=0)
        except OSError as error:
            raise JobError("executor_unavailable") from error
        result = bytearray()
        too_large = Event()

        def send():
            try:
                with child.stdin as stream:
                    view = memoryview(raw)
                    while view:
                        written = stream.write(view[:65536])
                        if not written:
                            return
                        view = view[written:]
            except (ValueError, OSError):
                pass

        def collect():
            # communicate() 会读完所有输出。此处只在受信内存中保留上限以内的字节。
            try:
                with child.stdout as stream:
                    while chunk := stream.read(16384):
                        if len(result) + len(chunk) > job.output:
                            too_large.set()
                            return
                        result.extend(chunk)
            except (ValueError, OSError):
                pass

        reader, writer = Thread(target=collect, daemon=True), Thread(target=send, daemon=True)
        reader.start()
        writer.start()
        try:
            while child.poll() is None:
                if too_large.is_set():
                    raise JobError("output_limit")
                if disconnected():
                    raise JobError("disconnected")
                if monotonic() >= deadline:
                    raise JobError("deadline")
                try:
                    child.wait(0.1)
                except subprocess.TimeoutExpired:
                    pass
        finally:
            if child.poll() is None:
                # 收尾由外层按容器 ID 完成，不能只依赖客户端进程退出。
                try:
                    child.kill()
                    child.wait(timeout=2)
                except (OSError, subprocess.SubprocessError) as error:
                    raise JobError("cleanup_uncertain") from error
            reader.join(timeout=2)
            writer.join(timeout=2)
        if too_large.is_set():
            raise JobError("output_limit")
        if child.returncode in (125, 126, 127):
            raise JobError("executor_unavailable")
        if child.returncode or reader.is_alive() or writer.is_alive():
            if kind in DOCUMENTS:
                raise JobError("document_failed")
            raise script_error(child.returncode, result)
        return load_json(result)
