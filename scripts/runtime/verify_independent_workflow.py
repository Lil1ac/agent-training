"""用隔离服务验证工作流、节点能力、交卷和审计。"""

import argparse
from hashlib import sha256
from contextlib import ExitStack, contextmanager
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
import re
import shutil
import subprocess
from tempfile import TemporaryDirectory
from threading import Thread
from time import monotonic, sleep
from uuid import uuid4
from zipfile import ZipFile

import httpx

from release_classroom_platform import ROOT, classroom_platform, snapshot_packages
from verify_training_task_config import GRADING_CASE, require, verify


def assert_independent(jars):
    """检查运行链路所需的实现确实打入候选包。"""
    required = {"lab": "lab/common/runtime/student/StudentWorkflowEngine",
                "resource": "resource/nativeflow/DirectModelClient"}
    for service, implementation in required.items():
        with ZipFile(jars[service]) as package:
            require(f"BOOT-INF/classes/com/agent/training/{implementation}.class" in package.namelist(),
                    f"{service} 未包含 {implementation}")


class LocalRequests(list):
    """保留路径计数，另外只在内存中核对合成练习的角色与消息摘要。"""

    def __init__(self):
        super().__init__()
        self.chat_messages = []

    @staticmethod
    def digest(role, text):
        return role, sha256(text.encode("utf-8")).digest()

    def capture(self, raw):
        messages = json.loads(raw).get("messages") or []
        content = messages[-1].get("content") if messages else None
        if isinstance(content, str) and (content in (CHAT_QUESTION, CHAT_FOLLOWUP, CHAT_RESUME)
                                         or content.startswith("活动主题：")):
            self.chat_messages.append([self.digest(m["role"], m["content"]) for m in messages])


@contextmanager
def local_services(*, lesson_only=False, model_port=None):
    # 真实计数只开放到显式选择的回环端口，不允许静默回落到替身。
    if model_port is not None and (not lesson_only or type(model_port) is not int or not 1 <= model_port <= 65535):
        raise ValueError("模型计数需要独立的本机模型端口")
    events = LocalRequests()

    class Handler(BaseHTTPRequestHandler):
        def do_POST(self):
            size = int(self.headers.get("Content-Length", 0))
            if not 0 < size <= 1024 * 1024:
                self.send_error(413)
                return
            raw = self.rfile.read(size)
            events.append(self.path)
            if self.path == '/v1/chat/completions':
                events.capture(raw)
            if model_port is not None and self.path == "/v1/chat/completions":
                try:
                    reply = httpx.post(f"http://127.0.0.1:{model_port}/v1/chat/completions", content=raw,
                                       headers={"Content-Type": "application/json"}, timeout=50,
                                       trust_env=False, follow_redirects=False)
                except httpx.HTTPError:
                    self.send_error(502)
                    return
                self.reply(reply.status_code, reply.content)
                return
            data = json.loads(raw)
            if self.path == "/lesson":
                result = {"keyword": data["keyword"]}
            elif lesson_only:
                self.send_error(404)
                return
            elif self.path == "/v1/chat/completions" and data["model"] == "ecnu-plus":
                content = data["messages"][-1]["content"]
                if content.startswith("题目 "):
                    # 即使使用替身也要求算式经 HTTP 传到模型，第二次请求再从真实工具观察提取数值。
                    expression = json.loads(content.removeprefix("题目 "))["keyword"]
                    left, right = map(int, expression.split(" × "))
                    answer = {"type": "tool", "name": "math.calculate",
                              "arguments": {"left": left, "op": "*", "right": right}}
                elif content.startswith("计算 "):
                    left, right = map(int, content.removeprefix("计算 ").split(" × "))
                    # 两份作答的最终数字都正确，只有第二个隐藏用例违反工具参数顺序。
                    if (left, right) == (5, 9):
                        left, right = right, left
                    answer = {"type": "tool", "name": "math.calculate",
                              "arguments": {"left": left, "op": "*", "right": right}}
                elif content == "查询章节 第一章":
                    answer = {"type": "tool", "name": "mcp.catalog", "arguments": {"keyword": "第一章"}}
                elif content.startswith("工具观察数据\n"):
                    observation = json.loads(content.split("\n")[1])
                    field = "text" if observation["name"] == "mcp.catalog" else "value"
                    answer = {"type": "final", "text": str(observation["result"][field])}
                elif "各项语义规则" in data["messages"][0]["content"]:
                    requirement = json.loads(data["messages"][-1]["content"])
                    item, = requirement["items"]
                    target = "45" if item["code"] == "semantic" else GRADING_CASE["topic"]
                    evidence = "E999" if item["code"] == "badQuote" else next(
                        key for key, line in item["output"].items() if target in line)
                    answer = {"judgments": [{"code": item["code"], "status": "PASSED",
                                             "message": "符合要求", "evidence": evidence}]}
                elif '"class_id"' in data["messages"][0]["content"]:
                    answer = {"class_id": "plan" if "25" in data["messages"][-1]["content"] else "other"}
                elif "字段 " in data["messages"][0]["content"]:
                    answer = {"minutes": 25, "rounds": 3}
                elif content in (CHAT_QUESTION, CHAT_FOLLOWUP, CHAT_RESUME):
                    # 检查实际发给模型的完整角色顺序，不能只核对前端显示的消息 ID。
                    context = [(m["role"], m["content"]) for m in data["messages"][1:]]
                    if data["messages"][0]["role"] != "system":
                        answer = "缺少系统指令"
                    elif context == [("user", CHAT_QUESTION)]:
                        answer = "已记住"
                    elif context == [("user", CHAT_QUESTION), ("assistant", "已记住"), ("user", CHAT_FOLLOWUP)]:
                        answer = "木星"
                    elif context == [("user", CHAT_QUESTION), ("assistant", "已记住"), ("user", CHAT_FOLLOWUP),
                                     ("assistant", "木星"), ("user", CHAT_RESUME)]:
                        answer = "复习木星"
                    elif context == [("user", CHAT_FOLLOWUP)]:
                        answer = "尚未提供"
                    else:
                        answer = "历史有误"
                elif content.startswith("活动主题："):
                    if "只回复组名" in content:
                        answer = "星河" if any("我们小组叫星河" in msg["content"] for msg in data["messages"]) else "未知"
                    else:
                        answer = next(line.split("：", 1)[1] for line in content.splitlines() if line.startswith("地点："))
                elif content.startswith("实训轮次 "):
                    # 超过四轮后，模型只能收到最近四个完整的问答对，按原始顺序排列。
                    turn = int(content.split()[-1])
                    recent = [(role, f"{label} {i}") for i in range(max(1, turn - 4), turn)
                              for role, label in (("user", "实训轮次"), ("assistant", "已完成"))]
                    history = [(m["role"], m["content"]) for m in data["messages"][1:-1]]
                    answer = f"已完成 {turn}" if recent == history else "历史窗口有误"
                elif "图书" in content:
                    answer = "图书馆周一开放"
                else:
                    self.send_error(400)
                    return
                result = {"choices": [{"message": {"role": "assistant", "content": answer if isinstance(answer, str) else json.dumps(answer)}}],
                          "usage": {"prompt_tokens": 10, "completion_tokens": 5}}
            elif self.path == "/v1/rerank" and data.get("model") == "ecnu-rerank":
                candidates = data.get("documents")
                if data.get("return_documents") is not False or not isinstance(candidates, list) or not 1 <= len(candidates) <= 16:
                    self.send_error(422)
                    return
                # 固定校验语料的协议替身。非预期正文进入候选一律拒绝。
                from resource_storage_fixture import CORPUS, QUESTION
                if data.get("query") != QUESTION or any(item not in CORPUS for item in candidates):
                    self.send_error(422)
                    return
                indexes = sorted(range(len(candidates)), key=lambda i: CORPUS.index(candidates[i]))
                result = {"results": [{"index": idx, "relevance_score": 1 - rank / 10}
                                       for rank, idx in enumerate(indexes[:data["top_n"]])]}
            elif self.path == "/v1/embeddings" and data["model"] == "ecnu-embedding-small":
                # 固定分数便于验收排序，保持与校方文本向量一致的维度和存储长度。
                from resource_storage_fixture import fixture_vector
                result = {"data": [{"index": i, "embedding": fixture_vector(x)}
                                   for i, x in enumerate(data["input"])]}
            else:
                self.send_error(400)
                return
            self.reply(200, json.dumps(result, ensure_ascii=False).encode())

        def reply(self, status, body):
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *args):
            pass

    with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
        worker = Thread(target=server.serve_forever, daemon=True)
        worker.start()
        try:
            yield f"http://127.0.0.1:{server.server_port}", events
        finally:
            server.shutdown()
            worker.join(5)


def node(key, kind, parent=None, **fields):
    result = {"id": key, "data": {"type": kind, "title": key, **fields}}
    if parent:
        result["parentId"] = parent
    return result


def edge(start, end, port=None):
    return {"source": start, "target": end, **({"port": port} if port else {})}


def run(client, student, request, *, completed=None, mode="experiment"):
    response = client.post(f"/lab/{mode}/execute/stream", headers=student, json=request)
    require(response.status_code == 200, f"执行请求 HTTP {response.status_code}")
    frames = [json.loads(line[5:].strip()) for line in response.text.splitlines()
              if line.startswith("data:") and line[5:].strip().startswith("{")]
    if completed is not None:
        completed.extend(f["data"] for f in frames if f.get("event") == "node_finished")
    receipts = [f["data"] for f in frames if f.get("event") == "run_receipt"]
    finished = [f["data"] for f in frames if f.get("event") == "workflow_finished"]
    # 仅用于隔离数据，报错时不回显认证头、请求或模型消息。
    # 排队、开始和终态刷新都可以携带回执，所有事件必须属于同一运行单。
    if len({r["runId"] for r in receipts}) != 1 or len(finished) != 1:
        kinds = [f.get("event") for f in frames]
        error = next((str(f.get("message", f.get("data", "")))[:200] for f in frames if f.get("event") == "error"), "")
        if "application/json" in response.headers.get("content-type", ""):
            error = str(response.json().get("error", ""))[:200]
        raise AssertionError(f"运行回执或终态不完整 {kinds} {error}")
    result = finished[0]
    require(result["engine"] == "JAVA_DAG_V1" and result["status"].upper() == "SUCCEEDED",
            f"引擎执行异常 {result.get('status')} {result.get('error')}")
    return receipts[0]["runId"], result


def run_twice(client, student, request, *, events, expected, completed=None, mode="experiment"):
    """分别验首次调用与原单重放，返回内容相同也不能掩盖重复推理。"""
    start = len(events) if events is not None else 0
    first = run(client, student, request, completed=completed, mode=mode)
    if events is not None:
        require(events[start:] == expected, "首次执行的外部请求数量或顺序不符")
    require(run(client, student, request, mode=mode) == first, "幂等重放丢失原运行单或改变了结果")
    if events is not None:
        require(events[start:] == expected, "原单重放产生了额外调用")
    return first


def await_audit(call, student, params, run_id):
    # 审计异步投递。先等列表出现该运行单，再按 ID 读取实际保存的事件。
    deadline = monotonic() + 20
    while monotonic() < deadline:
        page = call("GET", "/execution-trace/list", student, params={**params, "size": 10})
        if any(row["id"] == run_id for row in page["items"]):
            break
        sleep(0.2)
    else:
        raise AssertionError("运行单的审计轨迹未投递")
    return call("GET", "/execution-trace/" + run_id, student)


def verify_audit(call, student, params, run_id, result, completed):
    trace = await_audit(call, student, params, run_id)
    require(trace["outputs"] == result["outputs"], "审计输出与原响应不符")
    logs = trace["parsedLogs"]
    if isinstance(logs, str):
        logs = json.loads(logs)
    summary = logs["summary"]
    require(summary["engine"] == "JAVA_DAG_V1" and summary["attempt"] == 1 and summary["restored_nodes"] == 0
            and summary.get("total_tokens") == result.get("total_tokens"), "审计摘要的引擎、执行轮次或用量有误")
    starts = [s["execution_metadata"]["instance"] for s in logs["steps"] if s["event"] == "node_started"]
    ends = [s["execution_metadata"]["instance"] for s in logs["steps"] if s["event"] == "node_finished"]
    require(len(set(ends)) == len(ends) and sorted(starts) == sorted(ends)
            and ends == [item["execution_metadata"]["instance"] for item in completed],
            "轨迹缺失并行实例，或完成顺序与运行事件不一致")


CHAT_QUESTION = "本次练习主题是木星，请只回复已记住"
CHAT_FOLLOWUP = "刚才说的练习主题是什么？只回复主题名"
CHAT_RESUME = "在主题前加上复习两个字"


def verify_chat(client, call, teacher, student, params, events, model=None):
    lesson = publish_example(call, teacher, "chat-workflow.json", model)
    base = {**params, **lesson, "inputs": {}}
    cursor = {}
    thread = None
    answers = []
    parents = []
    start = len(events.chat_messages)
    expected = []
    for turn, question in enumerate((CHAT_QUESTION, CHAT_FOLLOWUP, CHAT_RESUME), 1):
        if turn == 3:
            # 模拟刷新，第三轮只使用 Lab 恢复接口返回的会话头。
            view = call("GET", f"/lab/experiment/conversations/{thread}", student, params={"taskId": lesson["taskId"]})
            require(view["parentMessageId"] == parents[-1] and view["turn"] == 2 and
                    [p["question"] for p in view["messages"]] == [CHAT_QUESTION, CHAT_FOLLOWUP],
                    "恢复对话时的父消息或消息顺序不正确")
            cursor = {"conversation_id": view["conversationId"], "parent_message_id": view["parentMessageId"]}
        completed = []
        request = {**base, **cursor, "query": question, "requestId": str(uuid4())}
        run_id, result = run_twice(client, student, request, events=events, completed=completed,
                                   expected=["/v1/chat/completions"])
        thread = thread or result["conversation_id"]
        require(thread == result["conversation_id"] and run_id == result["message_id"] and turn == result["turn"],
                "聊天消息链异常")
        wire = events.chat_messages[start + turn - 1]
        if turn == 1:
            require(wire[0][0] == "system", "未提供系统指令")
            expected = wire[:1]
        expected.append(events.digest("user", question))
        require(wire == expected, "模型接收的角色、消息或历史顺序异常")
        answer = result["outputs"]["answer"]
        expected.append(events.digest("assistant", answer))
        answers.append(answer.strip(" 。.！!"))
        parents.append(run_id)
        cursor = {"conversation_id": thread, "parent_message_id": run_id}
        verify_audit(call, student, {**params, "taskId": lesson["taskId"]}, run_id, result, completed)
        trace = call("GET", "/execution-trace/" + run_id, student)
        require(trace.get("conversationId") == thread and trace["inputs"]["query"] == question,
                "聊天审计丢失会话或问题")
    require(answers[:2] == ["已记住", "木星"], "第二次模型调用没有用上首轮问答，或模型没有按要求回答")
    require(answers[2] and (model or answers[2] == "复习木星"), "恢复后没有生成回答")
    # 同时验证过期父消息和跨账号访问。两种情况返回相同的错误，且没有任何外部请求。
    from verify_training_task_config import register_student
    other_id, other = register_student(call)
    offset = len(events)
    history = f"/lab/experiment/conversations/{thread}"
    call("GET", history, other, params={"taskId": lesson["taskId"]}, error="conversation_conflict")
    call("GET", history.replace("/experiment/", "/standard/"), student, params={"taskId": lesson["taskId"]},
         error="conversation_conflict")
    for headers, owner, parent in [(student, params["userId"], parents[0]), (other, other_id, parents[-1])]:
        stale = {**base, "userId": owner, "query": CHAT_FOLLOWUP, "requestId": str(uuid4()),
                 "conversation_id": thread, "parent_message_id": parent}
        call("POST", "/lab/experiment/execute", headers, json=stale, error="conversation_conflict")
    require(len(events) == offset, "拒绝续写前发生了不必要的模型调用")
    _, empty = run_twice(client, student, {**base, "query": CHAT_FOLLOWUP, "requestId": str(uuid4())},
                         events=events, expected=["/v1/chat/completions"])
    # 实际模型可能猜测一个主题。隔离性以模型请求不包含任何旧问答为准。
    require(empty["conversation_id"] != thread and empty["turn"] == 1 and
            len(events.chat_messages) == start + 4 and
            events.chat_messages[-1] == [expected[0], events.digest("user", CHAT_FOLLOWUP)] and
            (model or empty["outputs"]["answer"] == "尚未提供"), "同一账号新对话带入了旧历史")
    summary = {"turns": 3, "answers": answers, "replayCalls": 0, "newThreadVerified": True,
               "staleParentRejected": True, "otherUserRejected": True, "historyVerified": True}
    if not model:
        summary["standard"] = verify_standard_chat(client, call, student, base, events, cursor)
    return summary


def verify_standard_chat(client, call, student, base, events, experiment):
    """同一门课在标准演练和自由实验中各自维护进度、会话和重置边界。"""
    params = {"taskId": base["taskId"], "userId": base["userId"]}
    start = len(events)
    call("POST", "/lab/standard/execute", student, error="conversation_conflict",
         json={**base, **experiment, "query": CHAT_FOLLOWUP, "requestId": str(uuid4())})
    cursor = {}
    for turn in range(1, 7):
        completed = []
        request = {**base, **cursor, "query": f"实训轮次 {turn}", "requestId": str(uuid4())}
        run_id, result = run_twice(client, student, request, mode="standard", completed=completed, events=events,
                                   expected=["/v1/chat/completions"])
        require(result["turn"] == turn and result["outputs"]["answer"] == f"已完成 {turn}",
                "标准演练未按四轮窗口发送完整历史")
        cursor = {"conversation_id": result["conversation_id"], "parent_message_id": run_id}
    verify_audit(call, student, params, run_id, result, completed)
    history = "/lab/standard/conversations/" + cursor["conversation_id"]
    view = call("GET", history, student, params={"taskId": params["taskId"]})
    require(view["turn"] == 6 and view["parentMessageId"] == run_id and
            view["messages"] == [{"question": f"实训轮次 {i}", "answer": f"已完成 {i}"} for i in range(3, 7)],
            "标准演练恢复窗口不正确")
    call("POST", "/lab/standard/reset", student, params=params)
    call("GET", history, student, params={"taskId": params["taskId"]}, error="conversation_conflict")
    call("POST", "/lab/standard/execute", student, error="conversation_conflict",
         json={**base, **cursor, "query": CHAT_FOLLOWUP, "requestId": str(uuid4())})
    other = call("GET", "/lab/experiment/conversations/" + experiment["conversation_id"], student,
                 params={"taskId": params["taskId"]})
    require(other["parentMessageId"] == experiment["parent_message_id"] and
            events[start:] == ["/v1/chat/completions"] * 6,
            "标准演练影响了自由实验会话，或发生额外模型调用")
    return {"turns": 6, "latestPairs": 4, "modeIsolated": True, "resetRejected": True}


def verify_flow(client, call, teacher, student, params, events, model=None, *, count_model=False):
    """真实模型直连时只记录教学 HTTP，启用计数后再逐次核对模型请求。"""
    measured = not model or count_model
    expected_requests = ["/lesson"] + (["/v1/chat/completions"] * 2 if measured else [])
    lesson = publish_example(call, teacher, "independent-workflow.json", model)
    cases = [(6, 7), (13, 9)] if model else [(6, 7)]
    results = []
    for minutes, rounds in cases:
        completed = []
        inputs = {"q": " 搜索 , 评估 ", "minutes": minutes, "rounds": rounds}
        request = {**params, **lesson, "requestId": str(uuid4()), "inputs": inputs}
        run_id, result = run_twice(client, student, request, completed=completed,
                                   events=events, expected=expected_requests)
        total = minutes * rounds
        expected = {"topics": "搜索、评估", "answer": f"逐轮累计 {total} 分钟，计算器复核 {total} 分钟"}
        require(result["outputs"] == expected, "工作流输出与练习计划不符")
        phases = [item["execution_metadata"].get("agent_phase") for item in completed
                  if item["node_id"] == "agent"]
        require(phases == ["model", "tool", "model", None], "Agent 未完成决策、工具、复核和汇总")
        require(sum(n["node_id"] == "inc" for n in completed) == rounds, "循环未按学生输入的轮数结束")
        require(sum(n["node_id"] == "label" for n in completed) == 2, "迭代次数不符")
        if not model:
            require(result.get("total_tokens") == 30, "Agent 消耗统计不符")
        verify_audit(call, student, {"taskId": lesson["taskId"], "userId": params["userId"]}, run_id, result, completed)
        results.append({"rounds": rounds, "minutes": total, "tokens": result.get("total_tokens"), "audit": True})
    # 超出可练习的轮数时，直接给出修改提示。图与引擎不变，只改变输入。
    start = len(events)
    ignored = []
    invalid = {**request, "requestId": str(uuid4()), "inputs": {**inputs, "rounds": 11}}
    _, other = run(client, student, invalid, completed=ignored)
    require(other["outputs"]["answer"] == "请填写正数分钟数和 1 至 10 的整数轮数"
            and len(events) == start and all(item["node_id"] not in ("agent", "fetch") for item in ignored),
            "未命中分支产生了外部调用")
    return {"cases": results, "itemsPerRun": 2, "agentDecisionsPerRun": 2, "httpCallsPerRun": 1,
            "modelCallsPerRun": 2 if measured else None, "replayHttpCalls": 0, "inactiveHttpCalls": 0,
            "replayModelCalls": 0 if measured else None, "inactiveModelCalls": 0 if measured else None}


def publish_example(call, teacher, file, model=None):
    lesson = json.loads((ROOT / "docs/examples" / file).read_text(encoding="utf-8"))
    if model:
        for item in lesson["graph"]["nodes"]:
            if "model" in item["data"]:
                item["data"]["model"].update(name=model, completion_params={"temperature": 0, "max_tokens": 128})
    task = call("POST", "/task/manage/from-graph", teacher, json=lesson)
    call("POST", "/task/manage/" + task["id"] + "/publish", teacher)
    return {"taskId": task["id"], "graph": lesson["graph"]}


def run_structured(client, student, params, text, expected, *, events, calls):
    request = {**params, "requestId": str(uuid4()), "inputs": {"q": text, "topics": "检索,评估,检索"}}
    _, result = run_twice(client, student, request, events=events, expected=["/v1/chat/completions"] * calls)
    require(result["outputs"] == {"answer": "检索、评估 · " + expected}, "结构化输出与条件分支不符")
    return result


def verify_structured(client, call, teacher, student, params, events):
    published = {**params, **publish_example(call, teacher, "structured-workflow.json")}
    for text, expected, calls in (("每轮 25 分钟，练习 3 轮", "共 75 分钟", 2),
                                  ("晚点再安排", "请补充每轮时长和练习轮数", 1)):
        result = run_structured(client, student, published, text, expected, events=events, calls=calls)
        require(result.get("total_tokens") == 15 * calls, "结构化模型调用量计算有误")
    return {"completeCalls": 2, "incompleteCalls": 1, "replayCalls": 0}


def verify_disabled_extensions(call, teacher, student, params, catalog):
    """空配置仍能发布便携样例。准入时拒绝不存在的能力，不触发外部调用。"""
    require(not catalog["scriptLanguages"] and not any(t["name"].startswith("mcp.") for t in catalog["tools"]),
            "未配置的扩展不应出现在能力目录")
    require(call("GET", "/knowledge/student/upload-formats", student) == ["txt", "md"],
            "未配置文档服务时不能接受二进制文件")
    lesson = publish_example(call, teacher, "code-workflow.json")
    call("POST", "/lab/experiment/execute", student, error="invalid_workflow_plan",
         json={**params, **lesson, "requestId": str(uuid4()), "inputs": {"minutes": 25}})
    # 单独调用第三方工具，使缺少模型的异常无法掩盖未登记工具的行为。
    graph = {"flowVersion": "training.flow/1",
             "nodes": [node("s", "start", variables=[]),
                       node("t", "tool", tool="mcp.catalog", arguments={"keyword": "天文"}),
                       node("a", "answer", answer="{{#t.text#}}")],
             "edges": [edge("s", "t"), edge("t", "a")]}
    reply = call("POST", "/lab/experiment/execute", student, raw=True,
                 json={**params, "taskId": lesson["taskId"], "graph": graph, "requestId": str(uuid4()), "inputs": {}})
    require(reply.get("error", {}).get("code") == "invalid_workflow_plan" and "未注册" in str(reply["error"]),
            "未登记工具没有在资源核验阶段被拒绝")
    return {"scriptBlocked": True, "unregisteredToolBlocked": True, "textOnly": True}


def verify_offline(client, call, teacher, student, params, events):
    lesson = json.loads((ROOT / "docs/examples/offline-workflow.json").read_text(encoding="utf-8"))
    start = len(events)
    task = call("POST", "/task/manage/from-graph", teacher, json=lesson)
    require(task["workflowMode"] == lesson["mode"], "导入图的工作流模式与模板不符")
    published = call("POST", "/task/manage/" + task["id"] + "/publish", teacher)
    require(published.get("publishedVersionId"), "无模型示例发布失败")
    for minutes, advice in ((20, "可在九十分钟内完成三轮练习。"), (35, "总时长超过九十分钟，建议分两个时段练习。")):
        request = {**params, "taskId": task["id"], "requestId": str(uuid4()), "graph": lesson["graph"],
                   "inputs": {"q": " 搜索 , 评估 ", "minutes": minutes}}
        _, result = run(client, student, request)
        require(result["outputs"] == {"topics": "搜索、评估", "minutes": minutes * 3, "advice": advice},
                f"离线样例结果不符 {result['outputs']}")
    require(start == len(events), "离线示例调用了外部端点")
    return {"cases": 2, "externalCalls": 0}


def verify_grading(call, teacher, student, params, events):
    model = call("GET", "/models/catalog/llm", teacher)["defaultModel"]
    start = len(events)
    preview = f"/lab/generic-grading/{params['taskId']}/preview"
    for key, expected in (("topic", "PASSED"), ("badQuote", "ERROR")):
        case = {"name": "会议主题", "inputs": {k: v for k, v in GRADING_CASE.items() if k != "name"},
                "checks": [{"type": "SEMANTIC", "id": key, "label": "会议主题", "output": "minutes",
                            "criterion": "准确呈现会议主题"}]}
        payload = {"judgeModelId": model["id"], "testCase": case}
        call("POST", preview, student, status=403, json=payload)
        result = call("POST", preview, teacher, json=payload)
        require(result["status"] == expected and result["judgments"][0]["status"] == expected,
                f"语义评分结果或证据校验不符 {result.get('reason')} {result.get('status')}")
    require(events[start:] == ["/v1/chat/completions"] * 2, "裁判未直连或发生了重复调用")
    return {"teacherPreview": True, "unverifiedQuote": "ERROR"}


def verify_trajectory(client, call, teacher, student, params, events, *, live_model=None):
    """用同一组断言验证交卷。模拟端点查事件，真实校方请求由调用方核对本轮 Redis 用量明细。"""
    lesson = json.loads((ROOT / "docs/examples/agent-trajectory.task.json").read_text(encoding="utf-8"))
    if live_model:
        # 仅修改本轮临时题。注入一个数值正确但不按题目顺序传参的流程，检验是否会被判为通过。
        for key in ("templateGraph", "answerGraph"):
            node = next(n["data"] for n in lesson[key]["graph"]["nodes"] if n["id"] == "calculator")
            node["model"]["name"] = live_model
            node["model"]["completion_params"]["temperature"] = 0
            node["max_steps"] = 2
            node["instruction"] = ("两个整数相乘。首轮必须调用 math.calculate，固定将较大的数作为 left，"
                                   "较小的数作为 right，op 是 *。收到结果后只回答十进制数字，不带单位、空格和标点。")
    draft = call("POST", "/task/manage/config", teacher, json=lesson)
    task = draft["id"]
    manage = f"/task/manage/{task}"
    judge = call("GET", "/models/catalog/llm", teacher)["defaultModel"]["id"]

    def test(left, right):
        path = [{"tool": "math.calculate", "arguments": {"left": left, "op": "*", "right": right}, "cite": "value"}]
        return {"name": f"隐藏算式{left}", "inputs": {"q": f"{left} × {right}"}, "checks": [
            {"id": "exact", "label": "核对结果", "type": "EQUALS", "output": "answer", "expected": "45"},
            {"id": "procedure", "label": "按序传参", "type": "TRAJECTORY", "output": "answer",
             "expected": {"agentId": "calculator", "paths": [path], "maxTokens": 4096 if live_model else 80}},
            {"id": "semantic", "label": "回答有效", "type": "SEMANTIC", "output": "answer",
             "criterion": "只输出结果数字，不能附带多余步骤。"}]}

    grading = {"enabled": True, "judgeModelId": judge, "cases": [test(9, 5), test(5, 9)]}
    saved = call("PUT", manage + "/generic-grading", teacher, json=grading, raw=True)
    # 草稿接口直接返回配置，试判接口才使用带 code 的响应包装。
    require(saved.get("enabled") and len(saved.get("cases", [])) == 2
            and saved["cases"][0]["checks"][1]["expected"] == grading["cases"][0]["checks"][1]["expected"],
            "过程规则未完整保存")
    call("POST", manage + "/publish", teacher)
    args = {**params, "taskId": task}
    graph = lesson["answerGraph"]["graph"]
    view = call("GET", "/lab/standard/view", student, params=args)
    require("隐藏算式" not in str(view) and "TRAJECTORY" not in str(view), "学生视图泄露过程规则")
    call("POST", "/lab/standard/step/complete", student, json={**args, "graphData": graph})
    start = len(events) if events is not None else 0

    def execute(**extra):
        request = {**args, "inputs": {"q": "3 × 4"}, "graph": graph, "requestId": str(uuid4()), **extra}
        return run(client, student, request, mode="standard")

    first, original = execute()
    second, trial = execute(baseRunId=first)
    require(first != second and trial["base_run_id"] == first and trial["reused_nodes"] == 1
            and trial["outputs"] == original["outputs"] == {"answer": "12"},
            "增量试跑应仅复用开始节点，不得复用动态 Agent 或下游答案")
    call("POST", "/lab/standard/submit", student, params={"taskId": task}, json=graph,
         error="submission_requires_full_run")
    submitted, _ = execute()
    chat = "/v1/chat/completions"
    if events is not None:
        require(events[start:] == [chat] * 6, "公开执行或试跑错误复用了 Agent")
    call("POST", "/lab/standard/submit", student, params={"taskId": task}, json=graph)
    deadline = monotonic() + (180 if live_model else 35)
    while monotonic() < deadline:
        summary = call("GET", "/lab/standard/evaluation", student, params={"taskId": task})
        if summary["status"] not in ("PENDING", "RUNNING"):
            break
        sleep(.15)
    require(summary["status"] == "FAILED" and summary["passedCases"] == 1 and summary["totalCases"] == 2,
            f"预期答对但参数错误的作答被拒绝，实际 {summary['status']}")
    require(all(word not in str(summary) for word in ("隐藏算式", "math.calculate", "5 × 9", "9 × 5", "arguments")),
            "学生摘要泄露隐藏输入或工具证据")
    path = f"/lab/submissions/{submitted}/evaluation"
    call("GET", path, student, status=403)
    detail = call("GET", path, teacher)
    passed, failed = detail["cases"]
    require(passed["status"] == "PASSED" and passed["judgments"][0]["evidence"] == "45"
            and failed["status"] == "FAILED" and not failed.get("judgments"), "教师过程证据或规则短路不符")
    checks = {check["code"]: check["status"] for check in failed["checks"]}
    require(checks["exact"] == "PASSED" and checks["procedure"] == "FAILED", "未区分正确答案和错误动作")
    if events is not None:
        require(events[start:] == [chat] * 11, "两个隐藏用例应执行四次决策和一次语义评审")
    return {"cases": 2, "passed": 1, "blockedByArguments": 1, "hiddenDecisions": 4,
            "semanticCalls": 1, "incrementalSubmissionRejected": True, "studentSummaryRedacted": True}


def verify_private(client, call, student, params, events):
    owner = {"userId": params["userId"]}
    base = "/knowledge/student/datasets"
    start = len(events)
    dataset = call("POST", base, student, params=owner, json={
        "name": "个人笔记", "settings": {"indexingTechnique": "economy"}})["datasetId"]
    path = f"{base}/{dataset}/documents"
    first = "笔记要点" + "甲" * 996
    last = "末段 {{#s.q#}}"
    body = first + "乙" * 1000 + last
    uploaded = call("POST", path + "/upload", student, params=owner, files={"file": ("local.txt", body, "text/plain")})
    until = monotonic() + 20
    while monotonic() <= until:
        uploads = call("GET", path + "/uploads", student, params=owner)
        if uploads[0]["syncStatus"] == "READY":
            break
        sleep(0.2)
    else:
        raise AssertionError("个人资料索引未就绪")
    graph = {"flowVersion": "training.flow/1", "nodes": [
        node("s", "start", variables=[{"variable": "q", "type": "paragraph"}]),
        node("k", "knowledge-retrieval", dataset_id=dataset,
             query_variable_selector=["s", "q"], retrieval={"top_k": 1, "search_method": "full_text_search"}),
        node("z", "end", outputs=[{"variable": "items", "value_selector": ["k", "result"]}])],
        "edges": [edge("s", "k"), edge("k", "z")]}
    request = {**params, "requestId": str(uuid4()), "graph": graph, "inputs": {"q": "笔记"}}
    _, result = run(client, student, request)
    require(result["outputs"]["items"][0]["content"] == first, "本人的普通资料无法检索")
    from verify_training_task_config import register_student
    other_id, other = register_student(call)
    forbid = client.post("/lab/experiment/execute", headers=other, json={
        **request, "userId": other_id, "requestId": str(uuid4())})
    require((forbid.status_code == 403 or forbid.status_code == 200 and forbid.json().get("error"))
            and "笔记要点" not in forbid.text, "其他学生访问私有资料未被拒绝")
    document = uploaded["documentId"]
    listing = call("GET", f"/knowledge/datasets/{dataset}/documents", student, params=owner)
    require(listing["page"] == 1 and listing["pageSize"] == 20 and listing["total"] >= 1
            and any(item["id"] == document and item["syncStatus"] == "READY" for item in listing["items"]),
            "资料预览未按平台分页返回已就绪的文档")
    graph = {"flowVersion": "training.flow/1", "nodes": [
        node("s", "start", variables=[]),
        node("d", "document-extractor", dataset_id=dataset, document_id=document),
        node("z", "answer", answer="{{#d.text#}}")],
        "edges": [edge("s", "d"), edge("d", "z")]}
    request = {**params, "requestId": str(uuid4()), "graph": graph, "inputs": {}}
    _, result = run(client, student, request)
    require(result["outputs"] == {"answer": body}, "文档分段未按保存顺序输出或正文发生二次替换")
    forbid = client.post("/lab/experiment/execute", headers=other, json={
        **request, "userId": other_id, "requestId": str(uuid4())})
    require((forbid.status_code == 403 or forbid.status_code == 200 and forbid.json().get("error"))
            and "笔记要点" not in forbid.text, "文档节点绕过了私有资料权限")
    content_path = f"{path}/{document}/content"
    content = call("GET", content_path, student)
    middle = content["segments"]["items"][1]["id"]
    call("PUT", f"{content_path}/segments/{middle}", student, json={"revision": content["revision"], "enabled": False})
    until = monotonic() + 20
    while monotonic() < until:
        if call("GET", path + "/uploads", student, params=owner)[0]["syncStatus"] == "READY":
            break
        sleep(0.2)
    else:
        raise AssertionError("停用分段后索引未就绪")
    _, result = run(client, student, {**request, "requestId": str(uuid4())})
    require(result["outputs"] == {"answer": first + last}, "文档节点包含已停用分段")
    require(start == len(events), "全文检索或文档读取调用了外部端点")
    return {"owner": True, "strangerDenied": True, "orderedDocument": True, "disabledSegment": True, "externalCalls": 0}


def verify_knowledge(client, call, teacher, student, params, teacher_id, events):
    def ready():
        until = monotonic() + 20
        while monotonic() <= until:
            uploads = call("GET", path + "/uploads", teacher, params=owner)
            states = [x["syncStatus"] for x in uploads]
            require("FAILED" not in states, "资料索引失败")
            if len(states) == 2 and all(x == "READY" for x in states):
                return
            sleep(0.2)
        raise AssertionError("等待资料就绪超时")

    owner = {"userId": teacher_id}
    model = call("GET", "/models/catalog/llm", teacher)["defaultModel"]
    embedding = call("GET", "/models/catalog/text-embedding", teacher)["defaultModel"]
    base = "/knowledge/student/datasets"
    row = call("POST", base, teacher, params=owner, json={
        "name": "开放时间", "sharedForGrading": True,
        "settings": {"indexingTechnique": "high_quality", "embeddingModelId": embedding["id"]}})
    dataset = row["datasetId"]
    path = f"{base}/{dataset}/documents"
    target = call("POST", path + "/upload", teacher, params=owner,
                  files={"file": ("library.md", "图书馆周一开放", "text/markdown")})
    call("POST", path + "/upload", teacher, params=owner,
         files={"file": ("other.txt", "餐厅周三营业", "text/plain")})
    ready()
    document = target["documentId"]
    content_path = f"{path}/{document}/content"
    content = call("GET", content_path, teacher)
    segment = content["segments"]["items"][0]["id"]

    def search(expected):
        graph = {"flowVersion": "training.flow/1", "nodes": [
            node("s", "start", variables=[{"variable": "q", "type": "paragraph"}]),
            *[node(kind, "knowledge-retrieval", dataset_id=dataset,
                   query_variable_selector=["s", "q"], retrieval={"top_k": 1, "search_method": method})
              for kind, method in (("lexical", "full_text_search"), ("vector", "semantic_search"))],
            node("end", "end", outputs=[{"variable": key, "value_selector": [key, "result"]}
                                        for key in ("lexical", "vector")])],
            "edges": [edge("s", "lexical"), edge("s", "vector"), edge("lexical", "end"), edge("vector", "end")]}
        _, result = run(client, student, {**params, "requestId": str(uuid4()), "graph": graph,
                                          "inputs": {"q": "图书馆"}})
        for key in ("lexical", "vector"):
            hits = result["outputs"][key]
            require(len(hits) == 1 and hits[0]["content"] == expected and hits[0]["metadata"] == {
                "dataset_id": dataset, "document_id": document, "segment_id": segment}, "检索结果或证据编号不符")

    search("图书馆周一开放")
    trial = {"requestId": str(uuid4()), "datasetId": dataset, "modelId": model["id"], "question": "图书馆何时开放",
             "textTopK": 1, "vectorTopK": 1, "vectorWeight": 50, "keep": 1, "instruction": "请引用资料"}
    trials = "/lab/knowledge-qa/trials"
    answer = call("POST", trials, teacher, json=trial)
    require("图书馆周一开放" == answer["answer"] and answer["evidence"][0]["passage"]["segmentId"] == segment
            and answer["evidence"][0]["vectorRank"] == answer["evidence"][0]["textRank"] == 1,
            "双路融合试验未返回预期证据")
    count = len(events)
    retry = {**trial, "baseRunId": trial["requestId"], "requestId": str(uuid4()), "instruction": "请用一句话回答"}
    again = call("POST", trials, teacher, json=retry)
    require(again["evidence"] == answer["evidence"] and events[count:] == ["/v1/chat/completions"],
            "只修改提示词时重复执行了向量检索或复用了旧答案")
    call("PUT", f"{content_path}/segments/{segment}", teacher,
         json={"revision": content["revision"], "content": "图书馆周四开放"})
    ready()
    search("图书馆周四开放")
    return {"documents": 2, "lexical": True, "semantic": True, "edit": True, "evidenceReplay": True}


def verify_browser(gateway, teacher, student, teacher_id, student_id, events, *,
                   offline=False, extensions=False, tools_only=False, documents_task=None, attachments=False):
    """从标准输入传递本轮短期登录态，不写入磁盘、命令行或测试报告。"""
    node_binary = shutil.which("node")
    snapshot = os.environ.get("TRAINING_UI_SNAPSHOT")
    if snapshot:
        require(re.fullmatch(r"resource-web-[0-9]{8}-[0-9]{6}", snapshot), "前端构建快照名称无效")
    dist = ROOT / ".cache" / snapshot if snapshot else ROOT / "agent-training-web/dist"
    require(node_binary and (dist / "index.html").is_file(), "浏览器验收需要 Node 和前端构建")
    users = {role: {"role": role, "userId": actor, "token": headers["Authorization"].removeprefix("Bearer ")}
             for role, actor, headers in (("teacher", teacher_id, teacher), ("student", student_id, student))}
    start = len(events)
    document = None
    if documents_task:
        from base64 import b64encode
        from native_document_fixtures import word
        document = {"taskId": documents_task, "file": b64encode(word()).decode()}
    subprocess.run([node_binary, str(ROOT / "scripts/runtime/playwright/verify_independent.cjs")],
                   input=json.dumps({"gateway": gateway, "users": users, "offline": offline,
                                     "extensions": extensions, "toolsOnly": tools_only,
                                     "document": document, "attachments": attachments}).encode(), check=True, timeout=160)
    chat = "/v1/chat/completions"
    if attachments:
        require(events[start:] == ["/v1/embeddings", "/v1/rerank"], "附件和混合检索的模型调用序列不符")
        return {"browserPublish": True, "browserUpload": True, "browserRun": True,
                "browserRetrievalSettings": True, "browserHybrid": True}
    if extensions:
        expected = [chat] * (4 if documents_task else 2)
        require(events[start:] == expected, "浏览器工具决策或研学会话模型调用次数不符")
        exercises = 1 if tools_only else 2
        return {"published": 4 if documents_task else exercises, "runs": 5 if documents_task else exercises,
                "documentPreviewAndUpload": bool(documents_task), "visitTurns": 2 if documents_task else 0,
                "modelCalls": len(expected), "scriptEdit": not tools_only, "toolPanels": True,
                "campusParameterLimit": 4096}
    expected = [] if offline else [chat] * 3 + [chat, chat, chat, "/lesson", chat, chat, chat, chat, chat, chat]
    require(events[start:] == expected, "浏览器试跑的模型或 HTTP 调用次数不符")
    return {"stepPreview": True, "incremental": True, "trajectoryPreview": not offline,
            "published": 1 if offline else 4, "runs": 3 if offline else 11,
            "modelCalls": expected.count(chat), "httpCalls": expected.count("/lesson")}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--browser", action="store_true", help="附加生产前端、Chrome 和真实网关验收")
    parser.add_argument("--postgres-bin", help="本机 PostgreSQL 工具目录，改用临时数据库直读，不使用 Redis")
    parser.add_argument("--offline", action="store_true", help="不配置模型、向量或 HTTP 服务")
    args = parser.parse_args()
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as resources:
        directory = resources.enter_context(TemporaryDirectory(prefix="native-jars-", dir=cache))
        jars, packages = snapshot_packages(ROOT / "agent-training-backend", ROOT / directory)
        assert_independent(jars)
        url, events = (None, []) if args.offline else resources.enter_context(local_services())
        platform = resources.enter_context(classroom_platform(
            jars, model_url=url, lesson_url=url, postgres_bin=args.postgres_bin,
            embedding_model="ecnu-embedding-small" if url else None))
        with httpx.Client(base_url=platform.gateway_url + "/agent/api", timeout=60, trust_env=False) as client:
            def extra(client, call, teacher, student, params):
                capabilities = call("GET", "/lab/workflow/capabilities", student)
                require("math.calculate" in [t["name"] for t in capabilities["tools"]]
                        and "127.0.0.1" not in str(capabilities), "节点能力目录缺失或暴露了私有配置")
                endpoints = [e["name"] for e in capabilities["endpoints"]]
                require(endpoints == ([] if args.offline else ["demo"]), "HTTP 端点目录与本轮配置不符")
                identity = call("POST", "/users/login", json=platform.teacher_credentials)
                results = {}
                if args.offline:
                    for kind in ("llm", "text-embedding"):
                        catalog = call("GET", "/models/catalog/" + kind, student)
                        require(catalog["models"] == [] and not catalog.get("defaultModel"), "无模型配置时目录应为空")
                    results["modelFree"] = True
                    results["unconfigured"] = verify_disabled_extensions(call, teacher, student, params, capabilities)
                else:
                    results["flow"] = verify_flow(client, call, teacher, student, params, events)
                    results["knowledge"] = verify_knowledge(client, call, teacher, student, params, identity["userId"], events)
                    results["grading"] = verify_grading(call, teacher, student, params, events)
                    results["trajectory"] = verify_trajectory(client, call, teacher, student, params, events)
                    results["chat"] = verify_chat(client, call, teacher, student, params, events)
                    results["structured"] = verify_structured(client, call, teacher, student, params, events)
                results["offline"] = verify_offline(client, call, teacher, student, params, events)
                results["private"] = verify_private(client, call, student, params, events)
                if args.browser:
                    results["browser"] = verify_browser(platform.gateway_url, teacher, student,
                                                        identity["userId"], params["userId"], events, offline=args.offline)
                return results

            result = verify(client, teacher_headers=platform.teacher_headers, check_grading=True,
                            extra=extra)
    print(json.dumps({"passed": True, "classroom": result, "requests": events, "jarSha256": packages,
                      "databaseOnly": bool(args.postgres_bin)},
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
