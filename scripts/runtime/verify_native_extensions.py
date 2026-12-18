"""通过真实平台和短生命周期 Linux 容器验证脚本、MCP 和文档能力。"""

import argparse
from contextlib import ExitStack, contextmanager
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import secrets
import sys
from tempfile import TemporaryDirectory
from threading import Event, Thread
from time import monotonic, sleep
from uuid import uuid4

import httpx

from course_catalog import catalog, service as catalog_service
from release_classroom_platform import ROOT, classroom_platform, snapshot_packages
from verify_training_task_config import require, verify
from verify_independent_workflow import (assert_independent, await_audit, local_services, publish_example, run_twice,
                                         verify_audit, verify_browser)

sys.path.insert(0, str(ROOT / "workflow-runner"))
from execution import Executor
from server import Runner


@contextmanager
def runner_server(document_image=None):
    class JobLog(list):
        # 仅在停止用例中暂缓交付成功结果，避免依赖容器启动或网络延时猜测调用进度。
        def __init__(self):
            super().__init__()
            self.pending = Event()
            self.release = Event()
            self.release.set()

    class CountingExecutor(Executor):
        def run(self, kind, raw, disconnected):
            jobs.append(kind)
            start = monotonic()
            try:
                result = super().run(kind, raw, disconnected)
                if kind == "python3" and not jobs.release.is_set():
                    jobs.pending.set()
                    require(jobs.release.wait(12), "等待发送停止请求超时")
                return result
            finally:
                print("隔离任务 %s 用时 %.2fs" % (kind, monotonic() - start), file=sys.stderr, flush=True)

    jobs = JobLog()
    instance = "verify-" + uuid4().hex
    code_token = secrets.token_hex(32)
    document_token = secrets.token_hex(32) if document_image else ""
    executor = CountingExecutor(instance, {"document": document_image}, "")
    with Runner(0, executor, code_token, document_token) as server:
        thread = Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            yield {"runner_url": f"http://127.0.0.1:{server.server_port}", "code_token": code_token,
                   "document_token": document_token}, jobs
        finally:
            server.shutdown()
            thread.join(5)
    require(not executor._containers(), "隔离执行留下未回收的容器")


def verify_script_stop(client, call, student, request, jobs):
    start = len(jobs)
    jobs.release.clear()
    endpoint = "/lab/experiment/runs/"
    run_id = None
    terminal = []
    try:
        with client.stream("POST", "/lab/experiment/execute/stream", headers=student,
                           json={**request, "requestId": str(uuid4())}) as response:
            for line in response.iter_lines():
                if not line.startswith("data:") or not line[5:].strip().startswith("{"):
                    continue
                event = json.loads(line[5:])
                if event.get("event") == "run_receipt" and run_id is None:
                    run_id = event["data"]["runId"]
                    require(jobs.pending.wait(15), "脚本没有执行到待交付阶段")
                    receipt = call("POST", endpoint + run_id + "/stop", student)
                    require(receipt["stopRequested"] and receipt["status"] == "RUNNING",
                            "停止意图未保存，或已提前宣告停止")
                    jobs.release.set()
                elif event.get("event") == "workflow_finished":
                    terminal.append(event["data"]["status"])
    finally:
        jobs.release.set()
    require(run_id and terminal == ["stopped"], "停止请求未得到明确终态")
    receipt = call("GET", endpoint + run_id, student)
    require(receipt["status"] == "STOPPED" and jobs[start:] == ["python3"], "停止后仍然派发下游脚本")


def verify_code(client, call, teacher, student, params, jobs):
    lesson = publish_example(call, teacher, "code-workflow.json")
    request = {**params, **lesson, "inputs": {"minutes": 23}, "requestId": str(uuid4())}
    completed = []
    run_id, result = run_twice(client, student, request, completed=completed, events=jobs,
                               expected=["python3", "javascript"])
    require(result["outputs"] == {"answer": "三轮共 69 分钟"}, "双语言脚本未传递声明的结果")
    require(len([s for s in completed if s["execution_metadata"].get("external")]) == 2, "脚本缺失外部调用标记")
    verify_audit(call, student, {**params, "taskId": lesson["taskId"]}, run_id, result, completed)
    verify_script_stop(client, call, student, request, jobs)
    # 使用同一张图只改变第一个脚本。错误只能带固定类别和可选行号，不能泄漏异常文本。
    for source, marker in (
            ("def main(inputs):\n    return {'total': '69'}", "声明"),
            ("def main(inputs):\n    return private_value +", "第 2 行，脚本语法错误"),
            ("def solve(inputs):\n    return {}", "main(inputs)"),
            ("def main(inputs):\n    raise ValueError('private_value')", "第 2 行，脚本运行异常")):
        lesson["graph"]["nodes"][1]["data"]["code"] = source
        request["requestId"] = str(uuid4())
        start = len(jobs)
        response = client.post("/lab/experiment/execute/stream", headers=student, json=request)
        frames = [json.loads(line[5:]) for line in response.text.splitlines()
                  if line.startswith("data:") and line[5:].strip().startswith("{")]
        terminal = [f["data"] for f in frames if f.get("event") == "workflow_finished"]
        errors = [f["data"]["error"] for f in frames if f.get("event") == "node_finished" and f["data"].get("error")]
        require(len(terminal) == 1 and terminal[0]["status"] == "failed" and marker in terminal[0]["error"]
                and errors == [terminal[0]["error"]] and "private_value" not in errors[0]
                and jobs[start:] == ["python3"], f"未正确处理脚本错误或继续执行下游节点（{marker}）")
        if "private_value" in source:
            run_id = next(f["data"]["runId"] for f in frames if f.get("event") == "run_receipt")
            trace = await_audit(call, student, {**params, "taskId": lesson["taskId"]}, run_id)
            logs = trace["parsedLogs"]
            if isinstance(logs, str):
                logs = json.loads(logs)
            require(logs["summary"]["workflow_error"] == errors[0] and
                    any(s.get("error") == errors[0] for s in logs["steps"] if s.get("event") == "node_finished"),
                    "运行记录与脚本错误提示不一致")
    return {"languages": 2, "replayJobs": 0, "invalidTypeBlocked": True, "diagnosticsVerified": True,
            "stopBeforeDownstream": True}


@contextmanager
def classroom_mcp(official=False):
    if official:
        with sdk_mcp() as value:
            yield value
        return

    token = secrets.token_hex(32)
    sessions, calls = {}, []
    completed = []

    class Handler(BaseHTTPRequestHandler):
        def authorized(self):
            return self.headers.get("Authorization") == "Bearer " + token

        def do_POST(self):
            if self.path != "/mcp" or not self.authorized():
                return self.send_error(401)
            size = int(self.headers.get("Content-Length", 0))
            if not 0 < size <= 16384:
                return self.send_error(413)
            body = json.loads(self.rfile.read(size))
            method = body["method"]
            session = self.headers.get("Mcp-Session-Id")
            if method == "initialize":
                if session or body["params"]["protocolVersion"] != "2025-11-25":
                    return self.send_error(400)
                session = secrets.token_hex(12)
                sessions[session] = "init"
                result = {"protocolVersion": "2025-11-25", "capabilities": {"tools": {}},
                          "serverInfo": {"name": "course-catalog", "version": "1"}}
            elif self.headers.get("MCP-Protocol-Version") != "2025-11-25":
                return self.send_error(400)
            elif method == "notifications/initialized" and sessions.get(session) == "init" and "id" not in body:
                sessions[session] = "ready"
                self.send_response(202)
                self.end_headers()
                return
            elif method == "tools/call" and sessions.get(session) == "ready":
                params = body["params"]
                if params["name"] != "resolve_chapter" or set(params["arguments"]) != {"keyword"}:
                    return self.send_error(400)
                calls.append(params["arguments"]["keyword"])
                sessions[session] = "used"
                result = {"content": [{"type": "text", "text": catalog(calls[-1])}]}
            else:
                return self.send_error(400)
            response = json.dumps({"jsonrpc": "2.0", "id": body["id"], "result": result})
            sse = method == "tools/call"
            raw = ("event: message\r\ndata: " + response + "\r\n\r\n" if sse else response).encode()
            self.send_response(200)
            if not sse:
                self.send_header("Mcp-Session-Id", session)
            self.send_header("Content-Type", "text/event-stream" if sse else "application/json")
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)

        def do_DELETE(self):
            session = self.headers.get("Mcp-Session-Id")
            if not self.authorized() or sessions.pop(session, None) != "used":
                return self.send_error(400)
            completed.append(session)
            self.send_response(204)
            self.end_headers()

        def log_message(self, *args):
            pass

    with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
        thread = Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            yield {"mcp_url": f"http://127.0.0.1:{server.server_port}", "mcp_token": token}, calls
        finally:
            server.shutdown()
            thread.join(5)
    require(not sessions and len(completed) == len(calls), "MCP 会话未被逐次释放")


@contextmanager
def sdk_mcp():
    # 可选官方 SDK 互通验收，只在显式选择此模式时才需要额外依赖。
    import socket
    import uvicorn

    calls = []
    with socket.socket() as reserved:
        reserved.bind(("127.0.0.1", 0))
        port = reserved.getsockname()[1]
        service = catalog_service(port, calls)

        server = uvicorn.Server(uvicorn.Config(service.streamable_http_app(), log_level="error", access_log=False))
        thread = Thread(target=server.run, kwargs={"sockets": [reserved]}, daemon=True)
        thread.start()
        try:
            deadline = monotonic() + 15
            while not server.started and thread.is_alive() and monotonic() < deadline:
                sleep(0.05)
            require(server.started, "官方 MCP SDK 未启动")
            yield {"mcp_url": f"http://127.0.0.1:{port}", "mcp_token": ""}, calls
        finally:
            server.should_exit = True
            thread.join(10)
    require(not thread.is_alive(), "官方 MCP 服务未正常关闭")


def verify_mcp(client, call, teacher, student, params, calls, events, model=None):
    lesson = publish_example(call, teacher, "mcp-workflow.json", model)
    topics = ["天文", "自然"] if model else ["天文"]
    answers = []
    for topic in topics:
        request = {**params, **lesson, "inputs": {"topic": topic}, "requestId": str(uuid4())}
        completed = []
        start = len(events)
        chapter = catalog(topic)
        run_id, result = run_twice(client, student, request, completed=completed, events=calls,
                                   expected=[topic, chapter])
        require(result["outputs"]["answer"] == f"{chapter} · {catalog(chapter)}", "第三方工具输出未用于最终回答")
        answers.append(result["outputs"]["answer"])
        require(events[start:] == ["/v1/chat/completions"] * 2, "Agent 决策请求数量与计划不符")
        remote = [s["execution_metadata"] for s in completed if s["execution_metadata"].get("external")]
        require(len(remote) == 2 and remote[-1].get("tool") == "mcp.catalog", "MCP 调用没有对应的独立轨迹")
        verify_audit(call, student, {**params, "taskId": lesson["taskId"]}, run_id, result, completed)
    return {"direct": len(topics), "agent": len(topics), "answers": answers,
            "replayCalls": 0, "modelCalls": 2 * len(topics)}


def document_library(call, student, params, name):
    owner = {"userId": params["userId"]}
    base = "/knowledge/student/datasets"
    dataset = call("POST", base, student, params=owner, json={
        "name": name, "settings": {"indexingTechnique": "economy"}})["datasetId"]
    path = f"{base}/{dataset}/documents"

    def upload(filename, data):
        item = call("POST", path + "/upload", student, params=owner,
                    files={"file": (filename, data, "application/octet-stream")})
        return item["documentId"]

    def ready(wanted):
        deadline = monotonic() + 90
        while monotonic() < deadline:
            rows = call("GET", path + "/uploads", student, params=owner)
            found = {r["documentId"]: r["syncStatus"] for r in rows}
            if all(found.get(key) == status for key, status in wanted.items()):
                return
            if any(found.get(key) == "FAILED" and status == "READY" for key, status in wanted.items()):
                raise AssertionError("资料解析失败 " + str([r.get("syncError") for r in rows if r["syncStatus"] == "FAILED"]))
            sleep(0.3)
        raise AssertionError("资料未达到预期状态")

    return dataset, path, upload, ready


def verify_visit(client, call, teacher, student, params, calls, events, jobs, model=None):
    """同一份文档原地修订后，旧对话必须在调用脚本、工具或模型之前失效。"""
    from native_document_fixtures import word_lines
    lesson = publish_example(call, teacher, "visit-workflow.json", model)
    dataset, path, upload, ready = document_library(call, student, params, "研学活动卡")
    source = (ROOT / "docs/examples/visit-card.txt").read_text(encoding="utf8").strip()
    before = len(jobs)
    document = upload("活动卡.docx", word_lines(source))
    ready({document: "READY"})
    require(jobs[before:] == ["docx"], "导入活动卡应只解析一次")
    participants = {n["id"]: n["data"] for n in lesson["graph"]["nodes"]}
    participants["read"].update(dataset_id=dataset, document_id=document)
    base = {**params, **lesson, "inputs": {}}
    questions = ("我们小组叫星河。请问活动地点在哪里？只回复地点名。",
                 "我们小组叫什么名字？只回复组名。", "请问活动地点在哪里？只回复地点名。")
    answers = []
    cursor = {}
    initial_thread = None

    for index, (topic, place, day, expected) in enumerate([
            ("天文", "四号展厅", "周四", "四号展厅"),
            ("天文", "四号展厅", "周四", "星河"),
            ("自然", "一号展厅", "周五", "一号展厅")]):
        if index == 2:
            page = f"{path}/{document}/content"
            original = call("GET", page, student)
            segment, = original["segments"]["items"]
            updated = f"主题：{topic}\n地点：{place}\n开放日：{day}"
            call("PUT", f"{page}/segments/{segment['id']}", student,
                 json={"revision": original["revision"], "content": updated})
            ready({document: "READY"})
            snapshot = len(jobs), len(calls), len(events or [])
            call("POST", "/lab/experiment/execute", student, error="conversation_conflict",
                 json={**base, **cursor, "requestId": str(uuid4()), "query": questions[index]})
            require(snapshot == (len(jobs), len(calls), len(events or [])), "失效会话触发了额外派发")
            cursor = {}

        completed = []
        offsets = len(jobs), len(calls), len(events.chat_messages) if events is not None else None
        request = {**base, **cursor, "requestId": str(uuid4()), "query": questions[index]}
        run_id, result = run_twice(client, student, request, completed=completed, events=events,
                                   expected=["/v1/chat/completions"])
        require(jobs[offsets[0]:] == ["python3"] and calls[offsets[1]:] == [topic],
                "脚本或章节调用重复，或将主题之外的数据发给工具")
        # 回环端点可核对实际消息。校方密钥只由资源服务持有，不通过本机代理截取校方请求。
        if events is not None:
            expected_wire = [events.digest("system", participants["tutor"]["prompt_template"][0]["text"])]
            if cursor:
                expected_wire.extend([events.digest("user", questions[0]), events.digest("assistant", answers[0])])
            prompt = f"活动主题：{topic}\n地点：{place}\n开放日：{day}\n学生问题：{questions[index]}"
            expected_wire.append(events.digest("user", prompt))
            require(events.chat_messages[offsets[2]:] == [expected_wire], "活动卡或历史问答未按预期发送给模型")
        answer = result["outputs"]["answer"]
        require(expected in answer.splitlines()[0] and answer.endswith("推荐预习：" + catalog(topic)),
                f"活动卡第 {index + 1} 次应答未包含预期内容")
        require(result["turn"] == (2 if index == 1 else 1), "活动卡会话轮次错误")
        if index == 0:
            initial_thread = result["conversation_id"]
        require((result["conversation_id"] == initial_thread) == (index < 2), "新旧活动卡会话未隔离")
        cursor = {"conversation_id": result["conversation_id"], "parent_message_id": run_id}
        answers.append(answer)
        verify_audit(call, student, {**params, "taskId": lesson["taskId"]}, run_id, result, completed)
    require(jobs[before:] == ["docx"] + ["python3"] * 3, "修订或重放重新解析了原文件")
    report = {"documentParses": 1, "scriptCalls": 3, "mcpCalls": 3,
              "staleTurnRejected": True, "modelRequestsObserved": events is not None}
    if events is not None:
        report.update(answers=answers, modelCalls=3, staleTurnCalls=0, replayCalls=0)
    else:
        report.update(verifiedAnswers=len(answers), replayedRuns=3)
    return report


def verify_documents(client, call, student, params, jobs):
    from native_document_fixtures import pdf, picture, word
    from verify_training_task_config import register_student
    from verify_independent_workflow import node, edge, run

    owner = {"userId": params["userId"]}
    dataset, path, upload, ready = document_library(call, student, params, "多格式课堂资料")
    start = len(jobs)
    mixed = upload("mixed.pdf", pdf())
    word_doc = upload("lesson.docx", word())
    png = upload("note.png", picture("PNG"))
    jpeg = upload("note.jpg", picture("JPEG"))
    wanted = {k: "READY" for k in (mixed, word_doc, png, jpeg)}
    ready(wanted)
    require(sorted(jobs[start:]) == ["docx", "jpeg", "pdf", "png"], "解析任务丢失或重复")
    content_path = f"{path}/{mixed}/content"
    saved = call("GET", content_path, student)
    parts = saved["segments"]["items"]
    require([(p["sourcePage"], p["extractionMethod"]) for p in parts] == [(1, "text"), (2, "ocr")],
            "混合 PDF 页码或提取方式不正确")
    original = saved["originalText"]
    require("Library opens Monday" in original and "MOON426" in "".join(original.split()), "混合 PDF 正文不完整")
    for key, expected in [(word_doc, "木星四号展厅"), (png, "PLAN2026"), (jpeg, "PLAN2026")]:
        content = call("GET", f"{path}/{key}/content", student)
        require(expected in "".join(content["originalText"].split()), "文档正文或图片识别不符")
    view = call("GET", f"/knowledge/datasets/{dataset}/documents/{mixed}/segments", student, params=owner)
    require(view["items"] == parts and view["total"] == 2 and view["page"] == 1 and view["pageSize"] == 20,
            "分段预览和正文的页码、内容或来源不一致")
    single = call("GET", f"/knowledge/datasets/{dataset}/documents/{mixed}/segments", student,
                  params={**owner, "page": 2, "size": 1})
    require(single == {"items": [parts[1]], "total": 2, "page": 2, "pageSize": 1},
            "分段分页没有精确返回第二页 OCR 结果")
    graph = {"flowVersion": "training.flow/1", "nodes": [
        node("s", "start", variables=[]),
        node("d", "document-extractor", title="读取混合资料", dataset_id=dataset, document_id=mixed),
        node("z", "answer", answer="{{#d.text#}}")],
        "edges": [edge("s", "d"), edge("d", "z")]}
    # 最后一次单篇读取会保存这张图。浏览器随后从该节点核对 PDF 页序和最新修订。
    for i, entry in enumerate(graph["nodes"]):
        entry["position"] = {"x": 20 + i * 345, "y": 150}
    for i, entry in enumerate(graph["edges"]):
        entry["id"] = "d" + str(i)
    request = {**params, "requestId": str(uuid4()), "graph": graph, "inputs": {}}
    _, result = run_twice(client, student, request, events=jobs, expected=[])
    require(result["outputs"]["answer"] == original, "文档节点未按页序读出正文")
    other_id, other = register_student(call)
    denied = client.get(content_path, headers=other)
    require((denied.status_code == 403 or denied.status_code == 200 and denied.json().get("error"))
            and "Library" not in denied.text, "其他学生读取到私有正文")
    denied = client.post("/lab/experiment/execute", headers=other, json={
        **request, "userId": other_id, "requestId": str(uuid4())})
    require((denied.status_code == 403 or denied.status_code == 200 and denied.json().get("error"))
            and "Library" not in denied.text, "文档节点绕过了资源归属")
    before = len(jobs)
    change = {"revision": saved["revision"], "content": "Updated moon chapter"}
    edit = f"{content_path}/segments/{parts[1]['id']}"
    call("PUT", edit, student, json=change)
    call("PUT", edit, student, json=change, error="knowledge_content_conflict")
    ready(wanted)
    _, changed = run(client, student, {**request, "requestId": str(uuid4())})
    require(changed["outputs"]["answer"] == "Library opens Monday\nUpdated moon chapter", "修改后读取到了旧版正文")
    require(len(jobs) == before, "仅编辑分段却重新解析了文件")
    require(call("GET", content_path, student)["originalText"] == original, "编辑分段改变了不可变原文")

    search = {"flowVersion": "training.flow/1", "nodes": [
        node("s", "start", variables=[{"variable": "q", "type": "paragraph"}]),
        node("k", "knowledge-retrieval", title="检索课堂资料", dataset_id=dataset,
             query_variable_selector=["s", "q"], retrieval={"top_k": 1, "search_method": "full_text_search"}),
        node("z", "end", outputs=[{"variable": "items", "value_selector": ["k", "result"]}])],
        "edges": [edge("s", "k"), edge("k", "z")]}
    for i, entry in enumerate(search["nodes"]):
        entry["position"] = {"x": 20 + i * 345, "y": 150}
    for i, entry in enumerate(search["edges"]):
        entry["id"] = "e" + str(i)
    _, hit = run(client, student, {**params, "requestId": str(uuid4()), "graph": search, "inputs": {"q": "四号展厅"}})
    require(hit["outputs"]["items"][0]["metadata"]["document_id"] == word_doc, "Word 表格没有进入检索索引")
    bad = upload("broken.pdf", b"%PDF-broken")
    ready({bad: "FAILED"})
    failed = call("GET", f"{path}/{bad}/content", student, raw=True)
    require(failed.get("error", {}).get("code") == "knowledge_content_failed" and jobs[before:] == ["pdf"],
            "损坏的 PDF 被发布或持续重试")
    # 只读取某一篇已就绪文档时，同库另一份损坏的原件不应阻断读取。
    _, remaining = run(client, student, {**request, "requestId": str(uuid4())})
    require(remaining["outputs"] == changed["outputs"] and jobs[before:] == ["pdf"],
            "无关的失败文档阻断了已就绪文档")
    return {"formats": 4, "mixedPdfPages": 2, "ocr": True, "wordSearch": True, "editWithoutReparse": True,
            "failedSiblingIsolated": True,
            "strangerDenied": True, "invalidBlocked": True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--browser", action="store_true", help="同时验证本地生产构建和 Chrome")
    parser.add_argument("--sdk", action="store_true", help="用官方 Python MCP SDK 1.x 代替最小协议服务器")
    parser.add_argument("--postgres-bin", help="使用本机 PostgreSQL 工具创建临时数据库，不使用 Redis")
    parser.add_argument("--tools-only", action="store_true", help="仅验收工具和 Agent，不启动脚本及文档服务")
    parser.add_argument("--documents", help="额外验证文档解析，传入本地解析镜像的完整 sha256 ID")
    args = parser.parse_args()
    if args.tools_only and args.documents:
        parser.error("--tools-only 不能与 --documents 同时使用")
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as resources:
        directory = resources.enter_context(TemporaryDirectory(prefix="extensions-", dir=cache))
        jars, packages = snapshot_packages(ROOT / "agent-training-backend", ROOT / directory)
        assert_independent(jars)
        runner, jobs = ({}, []) if args.tools_only else resources.enter_context(runner_server(args.documents))
        url, events = resources.enter_context(local_services())
        mcp, calls = resources.enter_context(classroom_mcp(args.sdk))
        platform = resources.enter_context(classroom_platform(
            jars, model_url=url, postgres_bin=args.postgres_bin, **runner, **mcp))
        with httpx.Client(base_url=platform.gateway_url + "/agent/api", timeout=110, trust_env=False) as client:
            def extra(client, call, teacher, student, params):
                catalog = call("GET", "/lab/workflow/capabilities", student)
                languages = [] if args.tools_only else ["python3", "javascript"]
                require(catalog["scriptLanguages"] == languages and "127.0.0.1" not in str(catalog)
                        and (args.tools_only or runner["code_token"] not in str(catalog)),
                        "脚本能力目录错误")
                tool, = [tool for tool in catalog["tools"] if tool["name"] == "mcp.catalog"]
                require(tool["inputs"] == {"keyword": "string"} and tool["outputs"] == {"text": "string"}
                        and (not mcp["mcp_token"] or mcp["mcp_token"] not in str(catalog)), "MCP 签名或凭据隔离错误")
                results = {"officialSdk": args.sdk}
                if not args.tools_only:
                    results["code"] = verify_code(client, call, teacher, student, params, jobs)
                results["mcp"] = verify_mcp(client, call, teacher, student, params, calls, events)
                formats = call("GET", "/knowledge/student/upload-formats", student)
                require(formats == (["txt", "md", "pdf", "docx", "png", "jpg", "jpeg"] if args.documents else ["txt", "md"]),
                        "上传格式与部署能力不匹配")
                if args.documents:
                    results["documents"] = verify_documents(client, call, student, params, jobs)
                    results["visit"] = verify_visit(client, call, teacher, student, params, calls, events, jobs)
                if args.browser:
                    identity = call("POST", "/users/login", json=platform.teacher_credentials)
                    start = len(jobs)
                    offset = len(calls)
                    results["browser"] = verify_browser(platform.gateway_url, teacher, student,
                                                        identity["userId"], params["userId"], events, extensions=True,
                                                        tools_only=args.tools_only,
                                                        documents_task=params["taskId"] if args.documents else None)
                    visit_jobs = ["docx", "python3", "python3"] if args.documents else []
                    visit_calls = ["天文", "天文"] if args.documents else []
                    require(jobs[start:] == languages + visit_jobs,
                            "画布脚本或解析调用次数与计划不符")
                    require(calls[offset:] == ["天文", "第一章"] + visit_calls, "画布 MCP 直接调用或 Agent 调用不符")
                return results

            result = verify(client, teacher_headers=platform.teacher_headers, check_grading=True,
                            extra=extra)
    print(json.dumps({"passed": True, "extensions": result["native"], "jobs": jobs,
                      "requests": events, "jarSha256": packages, "databaseOnly": bool(args.postgres_bin)}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
