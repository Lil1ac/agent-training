"""显式调用华师大模型。服务端直连，只使用临时平台中的合成教学练习。"""

import argparse
from contextlib import ExitStack
from dataclasses import dataclass, field
from hashlib import sha256
import json
import os
from pathlib import Path
import re
from tempfile import TemporaryDirectory
from time import monotonic, sleep
from uuid import UUID, uuid4

import httpx

from release_classroom_platform import REDIS_DATABASE, ROOT, classroom_platform, snapshot_packages
from verify_independent_workflow import (
    CHAT_FOLLOWUP, CHAT_QUESTION, assert_independent, edge, node, publish_example, run_twice, verify_audit,
    verify_trajectory,
)
from verify_training_task_config import require, verify
from verify_release_smoke import docker


@dataclass(frozen=True)
class Campus:
    chat: str
    key: str = field(repr=False)


def load_settings(file, environment):
    # 不执行 .env 的内容，也不将根配置导出给测试平台、Docker 或其他 Java 进程。
    conflicts = {"WORKFLOW_MODEL_URL", "WORKFLOW_MODEL_NAME", "WORKFLOW_MODEL_TOKEN", "WORKFLOW_EMBEDDING_MODEL", "WORKFLOW_RERANK_MODEL"}
    accepted = conflicts | {"ECNU_API_KEY", "ECNU_CHAT_MODEL"}
    values = {k: environment.get(k, "") for k in accepted}
    if file.is_file():
        for line in file.read_text(encoding="utf-8-sig").splitlines():
            name, sep, value = line.partition("=")
            if sep and name.strip() in accepted:
                values[name.strip()] = value.partition("#")[0].strip().strip("'\"")
    require(not any(values[n] for n in conflicts), "校方调用不能同时配置自定义模型")
    key = values["ECNU_API_KEY"]
    model = values["ECNU_CHAT_MODEL"] or "ecnu-plus"
    require(re.fullmatch(r"[!-~]{1,4096}", key), "请在项目根目录 .env 设置 ECNU_API_KEY")
    require(model in ("ecnu-plus", "ecnu-max"), "ECNU_CHAT_MODEL 必须是 ecnu-plus 或 ecnu-max")
    return Campus(model, key)


def verify_vector(client, call, student, params):
    selected = call("GET", "/models/catalog/text-embedding", student)["defaultModel"]
    require(selected and selected["provider"] == "platform" and selected["model"] == "ecnu-embedding-small",
            "校方向量模型绑定不符")
    owner = {"userId": params["userId"]}
    base = "/knowledge/student/datasets"
    dataset = call("POST", base, student, params=owner, json={
        "name": "合成资料", "settings": {"indexingTechnique": "high_quality", "embeddingModelId": selected["id"]}
    })["datasetId"]
    path = f"{base}/{dataset}/documents"
    source = "研学小组周四前往四号展厅。"
    document = call("POST", path + "/upload", student, params=owner,
                    files={"file": ("visit.txt", source, "text/plain")})["documentId"]
    deadline = monotonic() + 90
    while monotonic() < deadline:
        rows = call("GET", path + "/uploads", student, params=owner)
        state = next((row["syncStatus"] for row in rows if row["documentId"] == document), None)
        require(state != "FAILED", "校方向量索引失败")
        if state == "READY":
            break
        sleep(0.3)
    else:
        raise RuntimeError("校方向量索引未就绪")
    graph = {"flowVersion": "training.flow/1", "nodes": [
        node("s", "start", variables=[{"variable": "q", "type": "paragraph"}]),
        node("v", "knowledge-retrieval", dataset_id=dataset,
             query_variable_selector=["s", "q"], retrieval={"top_k": 1, "search_method": "semantic_search"}),
        node("end", "end", outputs=[{"variable": "hits", "value_selector": ["v", "result"]}])],
        "edges": [edge("s", "v"), edge("v", "end")]}
    request = {**params, "requestId": str(uuid4()), "graph": graph, "inputs": {"q": "研学地点在哪里？"}}
    _, result = run_twice(client, student, request, events=None, expected=None)
    hits = result["outputs"]["hits"]
    require(len(hits) == 1 and hits[0]["content"] == source and hits[0]["metadata"]["document_id"] == document,
            "语义检索未返回指定合成资料")
    return {"model": selected["model"], "indexed": True, "semanticRetrieval": True, "replayedRuns": 1}


def verify_rerank(client, call, student, params):
    # 两段完全合成的候选，全文召回不需要向量化，本场景只请求一次校方重排。
    from resource_storage_fixture import wait_for

    selected = call("GET", "/models/catalog/rerank", student)["defaultModel"]
    require(selected and selected["provider"] == "platform" and selected["model"] == "ecnu-rerank",
            "校方重排模型绑定不符")
    owner = {"userId": params["userId"]}
    base = "/knowledge/student/datasets"
    dataset = call("POST", base, student, params=owner, json={
        "name": "合成入馆须知", "settings": {"indexingTechnique": "economy"}})["datasetId"]
    path = f"{base}/{dataset}/documents"
    corpus = ["图书馆一楼只提供咖啡和茶水。", "图书馆的自习室位于三楼。"]
    for i, text in enumerate(corpus):
        call("POST", path + "/upload", student, params=owner,
             files={"file": (f"library-{i}.txt", text, "text/plain")})

    def ready():
        rows = call("GET", path + "/uploads", student, params=owner)
        return len(rows) == 2 and all(item["syncStatus"] == "READY" for item in rows)

    wait_for(ready, "合成资料全文索引未就绪")
    options = {"search_method": "full_text_search", "top_k": 2, "reranking_enable": False}
    graph = {"flowVersion": "training.flow/1", "nodes": [
        node("s", "start", variables=[{"variable": "q", "type": "paragraph"}]),
        node("k", "knowledge-retrieval", dataset_id=dataset,
             query_variable_selector=["s", "q"], retrieval=options),
        node("z", "end", outputs=[{"variable": "hits", "value_selector": ["k", "result"]}])],
        "edges": [edge("s", "k"), edge("k", "z")]}
    request = {**params, "graph": graph, "inputs": {"q": "图书馆的自习室在哪一层？"}}
    _, before = run_twice(client, student, {**request, "requestId": str(uuid4())}, events=None, expected=None)
    candidates = before["outputs"]["hits"]
    require(len(candidates) == 2 and {h["content"] for h in candidates} == set(corpus), "候选不是本轮合成语料")
    options.update(reranking_enable=True, reranking_model={"id": selected["id"]})
    _, after = run_twice(client, student, {**request, "requestId": str(uuid4())}, events=None, expected=None)
    hits = after["outputs"]["hits"]
    require(len(hits) == 2 and all(h in candidates for h in hits), "重排前后的证据不一致")
    return {"model": selected["model"], "candidates": 2, "sameReferences": True,
            "answerRankBefore": [h["content"] for h in candidates].index(corpus[1]) + 1,
            "answerRankAfter": [h["content"] for h in hits].index(corpus[1]) + 1,
            "replayedRuns": 2, "modelRequestsObserved": False}


def verify_turns(client, call, teacher, student, params, model):
    lesson = publish_example(call, teacher, "chat-workflow.json", model)
    cursor = {}
    for turn, (query, answer) in enumerate(((CHAT_QUESTION, "已记住"), (CHAT_FOLLOWUP, "木星")), 1):
        request = {**params, **lesson, **cursor, "requestId": str(uuid4()), "query": query, "inputs": {}}
        completed = []
        run_id, result = run_twice(client, student, request, events=None, expected=None, completed=completed)
        require(result["turn"] == turn and result["outputs"]["answer"].strip(" 。.！!") == answer,
                "校方模型未按预期完成两轮问答")
        verify_audit(call, student, {**params, "taskId": lesson["taskId"]}, run_id, result, completed)
        cursor = {"conversation_id": result["conversation_id"], "parent_message_id": run_id}
    return {"verifiedAnswers": 2, "replayedRuns": 2, "modelRequestsObserved": False}


def verify_agent_context(client, call, student, params, model, calls, key, *, reverse=False):
    """同一合成目录做完整上下文和按需回读对照，原单重放不能重新访问 MCP。"""
    from course_catalog import CONTEXT_SAMPLES, catalog

    source, code = catalog(key), CONTEXT_SAMPLES[key][2]
    goal = f"通过目录工具读出{key}的末尾校验码，只回答四位数字。"
    instruction = (
        '请依次执行。没有工具观察时，输出 {"type":"tool","name":"mcp.catalog","arguments":{"keyword":"' + key + '"}}。'
        '如果目录结果仅有 preview，必须先按系统给出的末页坐标回读目录，不能根据预览猜测答案。'
        '若工具已经给出 result.text 或回读的 text，则使用 final 回答，text 只写末尾的四位数字。')
    result = {}
    modes = [("full", 32768, 0), ("bounded", 4096, 1)]
    for name, cap, expected in (reversed(modes) if reverse else modes):
        agent = node("a", "agent", model={"provider": "platform", "name": model, "mode": "chat",
                                          "completion_params": {"temperature": 0, "max_tokens": 512}},
                     max_steps=3, context_bytes=cap, instruction=instruction, tools=["mcp.catalog"],
                     query="{{#s.q#}}")
        outputs = [{"variable": key, "value_selector": ["a", key]}
                   for key in ("text", "tool_calls", "observation_reads", "steps")]
        graph = {"flowVersion": "training.flow/1",
                 "nodes": [node("s", "start", variables=[{"variable": "q", "type": "paragraph"}]),
                           agent, node("end", "end", outputs=outputs)],
                 "edges": [edge("s", "a"), edge("a", "end")]}
        request = {**params, "graph": graph, "inputs": {"q": goal}, "requestId": str(uuid4())}
        completed = []
        try:
            run_id, finished = run_twice(client, student, request, events=calls, expected=[key],
                                         completed=completed)
        except AssertionError as error:
            # 只显示执行阶段、字节数和调用次数，不回显上游响应、输入或工具正文。
            phases = [((step.get("execution_metadata") or {}).get("agent_phase"),
                       ((step.get("outputs") or {}).get("context") or {}).get("bytes"))
                      for step in completed if (step.get("execution_metadata") or {}).get("agent_phase")]
            raise AssertionError(f"{key} {name} 阶段及输入字节 {phases}，累计工具调用 {len(calls)}。{error}") from error
        answer = finished["outputs"]
        verify_audit(call, student, params, run_id, finished, completed)
        decisions = [s["outputs"] for s in completed if s["execution_metadata"].get("agent_phase") == "model"]
        reads = [d["action"]["offset"] for d in decisions if d["action"]["type"] == "read_observation"]
        actual_code = answer.get("text") == code
        expected_offsets = [len(source) - 256] if expected else []
        require(reads == expected_offsets and answer == {
            "text": code, "tool_calls": 1, "observation_reads": expected, "steps": 2 + expected},
                f"{key} {name} 结果未通过。数字匹配 {actual_code}，模型调用 {len(decisions)}，"
                f"工具调用 {answer.get('tool_calls')}，回读偏移 {reads}")
        external = [s["outputs"] for s in completed if s["execution_metadata"].get("external")]
        require(len(external) == 1 and external[0]["result"]["text"] == source, "原始工具结果丢失")
        require(len(decisions) == 2 + expected and all(row["context"]["bytes"] <= cap for row in decisions),
                "模型输入超过上下文预算")
        context = decisions[1]["context"]
        require(context["compressed_steps"] == ([1] if expected else []), "压缩前后观察编号不符")
        result[name] = {"answer": answer["text"], "toolCalls": 1, "reads": expected, "modelCalls": len(decisions),
                        "readOffsets": reads, "inputBytes": [d["context"]["bytes"] for d in decisions],
                        "uncompressedSecondBytes": context["full_bytes"], "totalTokens": finished.get("total_tokens")}
    return result


def campus_ledger(platform, campus, start=0):
    """只读取本轮隔离容器中校方凭据池的记录，按预占顺序返回，不回显令牌或凭据摘要。"""
    name = platform.quota_redis
    require(re.fullmatch(r"agent-classroom-redis-[0-9a-f]{32}", name or ""), "需要本轮的隔离 Redis")
    pool = sha256(("https://chat.ecnu.edu.cn/open/api/v1\n" + campus.key).encode()).hexdigest()
    prefix = f"training:quota:{{{pool}}}:"

    def read(commands):
        # 复用临时 Redis 镜像中的客户端。通过标准输入批量读取，不把凭据写进命令行。
        raw = docker("exec", "-i", name, "sh", "-c",
                     f'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli -n {REDIS_DATABASE} --json -e',
                     input_bytes=("\n".join(commands) + "\n").encode()).stdout
        lines = raw.splitlines()
        require(len(lines) == len(commands), "隔离 Redis 用量记录不完整")
        return [json.loads(line) for line in lines]

    ids, = read([f"ZRANGE {prefix}calls {start} -1"])
    if not ids:
        return []
    details = read([f"HMGET {prefix}call:{UUID(ticket)} workload state model tokens micros" for ticket in ids])
    rows = []
    for lane, state, model, tokens, micros in details:
        require(None not in (lane, state, model, tokens, micros), "隔离 Redis 缺少模型调用明细")
        rows.append({"lane": lane, "state": state, "model": model, "tokens": int(tokens), "micros": int(micros)})
    return rows


def verify_agent_grading(client, call, teacher, student, params, campus, platform):
    """从独占的临时平台读取实发记录，遗漏、额外重试或缺失用量都不能算通过。"""
    initial = campus_ledger(platform, campus)
    result = verify_trajectory(client, call, teacher, student, params, None, live_model=campus.chat)
    rows = campus_ledger(platform, campus, len(initial))
    require([row["lane"] for row in rows] == ["INTERACTIVE"] * 6 + ["GRADING"] * 5,
            "应有 3 次公开运行、2 个隐藏用例各 2 轮决策和仅 1 次语义评审")
    require(all(row["model"] == campus.chat and row["state"] == "CONFIRMED" and row["tokens"] > 0 for row in rows),
            "真实评分的模型修订或用量未能核对")
    return {**result, "ledger": rows}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--postgres-bin", help="使用本机 PostgreSQL 工具创建临时数据库，配额仍使用隔离 Redis 容器")
    parser.add_argument("--live", action="store_true", required=True, help="明确允许校方推理，可能消耗额度")
    parser.add_argument("--agent-grading", action="store_true", help="真实交卷和隐藏过程判题，核对 11 次模型调用")
    parser.add_argument("--agent-context", nargs="?", choices=("basic", "extended"), const="basic",
                        help="使用本地 MCP 比较两种上下文窗口。默认一份长目录，extended 使用另三份目录")
    parser.add_argument("--visit", action="store_true", help="以三轮活动卡替换基本问答，使用官方 MCP SDK 与执行容器")
    parser.add_argument("--rerank-only", action="store_true", help="仅对两段合成资料做一次重排，不执行对话和向量模型")
    args = parser.parse_args(argv)
    require(sum((args.visit, args.rerank_only, bool(args.agent_context), args.agent_grading)) <= 1, "单次只运行一种扩展验收")
    campus = load_settings(ROOT / ".env", os.environ)
    os.environ.pop("ECNU_API_KEY", None)
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as stack:
        directory = stack.enter_context(TemporaryDirectory(prefix="campus-", dir=cache))
        jars, packages = snapshot_packages(ROOT / "agent-training-backend", Path(directory))
        assert_independent(jars)
        runner, tools = {}, {}
        if args.agent_context:
            from verify_native_extensions import classroom_mcp
            tools, calls = stack.enter_context(classroom_mcp())
        if args.visit:
            from verify_native_extensions import classroom_mcp, runner_server, verify_visit
            image = os.environ.get("RUNNER_DOCUMENT_IMAGE", "")
            require(re.fullmatch(r"sha256:[0-9a-f]{64}", image), "请设置文档解析镜像 ID")
            runner, jobs = stack.enter_context(runner_server(image))
            tools, calls = stack.enter_context(classroom_mcp(official=True))

        platform = stack.enter_context(classroom_platform(jars, campus=campus,
                                                         postgres_bin=args.postgres_bin, **runner, **tools))

        def extra(client, call, teacher, student, params):
            if args.rerank_only:
                return {"rerank": verify_rerank(client, call, student, params)}
            selected = call("GET", "/models/catalog/llm", student)["defaultModel"]
            require(selected and selected["provider"] == "platform" and selected["model"] == campus.chat,
                    "校方对话模型绑定不符")
            if args.agent_grading:
                result = verify_agent_grading(client, call, teacher, student, params, campus, platform)
                return {"chatModel": campus.chat, "agentGrading": result}
            if args.agent_context:
                from course_catalog import CONTEXT_SAMPLES
                keys = ["长目录"] if args.agent_context == "basic" else [k for k in CONTEXT_SAMPLES if k != "长目录"]
                samples = {}
                for i, key in enumerate(keys):
                    # 与基础目录交替先后顺序。每组使用新运行号，原单重放不得增加工具调用。
                    samples[key] = verify_agent_context(client, call, student, params, campus.chat, calls, key,
                                                        reverse=args.agent_context == "extended" and i % 2 == 0)
                    print(f"通过目录回读 {key}", flush=True)
                return {"chatModel": campus.chat, "agentContext": samples}
            result = {"chatModel": campus.chat, "embedding": verify_vector(client, call, student, params)}
            if args.visit:
                result["visit"] = verify_visit(client, call, teacher, student, params, calls, None, jobs, campus.chat)
            else:
                result["chat"] = verify_turns(client, call, teacher, student, params, campus.chat)
            return result

        with httpx.Client(base_url=platform.gateway_url + "/agent/api", timeout=110, trust_env=False) as client:
            result = verify(client, teacher_headers=platform.teacher_headers, check_grading=True,
                            extra=extra)
    print(json.dumps({"passed": True, "ecnu": result["native"], "jarSha256": packages,
                      "databaseOnly": bool(args.postgres_bin), "quotaRedis": bool(platform.quota_redis)}, indent=2))


if __name__ == "__main__":
    main()
