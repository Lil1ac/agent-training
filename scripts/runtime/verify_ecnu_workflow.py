"""显式调用华师大模型。服务端直连，只使用临时平台中的合成教学练习。"""

import argparse
from contextlib import ExitStack
from dataclasses import dataclass, field
import json
import os
from pathlib import Path
import re
from tempfile import TemporaryDirectory
from time import monotonic, sleep
from uuid import uuid4

import httpx

from release_classroom_platform import ROOT, classroom_platform, snapshot_packages
from verify_independent_workflow import (
    CHAT_FOLLOWUP, CHAT_QUESTION, assert_independent, edge, node, publish_example, run_twice, verify_audit,
)
from verify_training_task_config import require, verify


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


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--postgres-bin", help="使用本机 PostgreSQL 工具创建临时数据库，不使用 Redis")
    parser.add_argument("--live", action="store_true", required=True, help="明确允许校方推理，可能消耗额度")
    parser.add_argument("--visit", action="store_true", help="以三轮活动卡替换基本问答，使用官方 MCP SDK 与执行容器")
    parser.add_argument("--rerank-only", action="store_true", help="仅对两段合成资料做一次重排，不执行对话和向量模型")
    args = parser.parse_args(argv)
    require(not (args.visit and args.rerank_only), "单独验证重排不能同时执行研学活动")
    campus = load_settings(ROOT / ".env", os.environ)
    os.environ.pop("ECNU_API_KEY", None)
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as stack:
        directory = stack.enter_context(TemporaryDirectory(prefix="campus-", dir=cache))
        jars, packages = snapshot_packages(ROOT / "agent-training-backend", Path(directory))
        assert_independent(jars)
        runner, tools = {}, {}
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
                      "databaseOnly": bool(args.postgres_bin)}, indent=2))


if __name__ == "__main__":
    main()
