"""对已在本机运行的 OpenAI 兼容模型做独立验收，仅发送合成教学数据。"""

import argparse
from contextlib import ExitStack
import json
import os
import re
from pathlib import Path
from tempfile import TemporaryDirectory
from uuid import uuid4

import httpx

from release_classroom_platform import ROOT, classroom_platform, snapshot_packages
from verify_independent_workflow import (
    assert_independent, edge, local_services, node, publish_example, run_structured, run_twice, verify_chat, verify_flow,
)
from verify_training_task_config import require, verify


def verify_model(client, call, student, params, model, events=None):
    selected = call("GET", "/models/catalog/llm", student)["defaultModel"]
    require(selected and selected["model"] == model and selected["provider"] == "platform", "模型绑定不符")
    binding = {"name": model, "provider": "platform", "mode": "chat",
               "completion_params": {"temperature": 0, "max_tokens": 72}}

    def execute(middle, question):
        fields = {"answer": "text"}
        if middle["data"]["type"] == "agent":
            fields.update(steps="steps", tool_calls="tool_calls")
        outputs = [{"variable": name, "value_selector": ["m", key]} for name, key in fields.items()]
        graph = {"flowVersion": "training.flow/1",
                 "nodes": [node("s", "start", variables=[{"variable": "q", "type": "paragraph"}]),
                           middle, node("end", "end", outputs=outputs)],
                 "edges": [edge("s", "m"), edge("m", "end")]}
        request = {**params, "requestId": str(uuid4()), "graph": graph, "inputs": {"q": question}}
        calls = 2 if middle["data"]["type"] == "agent" else 1
        _, result = run_twice(client, student, request, events=events, expected=["/v1/chat/completions"] * calls)
        return {"outputs": result["outputs"], "tokens": result.get("total_tokens")}

    plain = execute(node("m", "llm", model=binding, prompt_template=[{"role": "user", "text": "{{#s.q#}}"}]),
                    "只回答数字，六乘七等于多少？")
    require(plain["outputs"]["answer"].strip() == "42", "基础对话未返回预期数字")
    instruction = ('使用 math.calculate 工具。尚无工具观察数据时只请求工具，比如计算三乘四输出 '
                   '{"type":"tool","name":"math.calculate","arguments":{"left":3,"op":"*","right":4}}。'
                   '请将3和4换成题目中的数字。在收到工具观察数据后，直接把 result 的 value 字段作为最终答案，'
                   '例如 {"type":"final","text":"12"}。')
    agent = node("m", "agent", model=binding, instruction=instruction, query="{{#s.q#}}",
                 max_steps=2, tools=["math.calculate"])
    decisions = []
    for question, expected in [("六乘七等于多少？", "42"), ("十三乘九等于多少？", "117")]:
        result = execute(agent, question)
        require(result["outputs"] == {"answer": expected, "steps": 2, "tool_calls": 1},
                "模型未在两轮内通过一次计算器调用给出正确答案")
        decisions.append(result)
    return {"llm": plain, "agent": decisions}


def verify_plans(client, call, teacher, student, params, model, events=None):
    published = {**params, **publish_example(call, teacher, "structured-workflow.json", model)}
    plans = []
    for text, expected, calls in (("每轮 25 分钟，练习 3 轮", "共 75 分钟", 2),
                                  ("还没有安排时间，晚点再决定", "请补充每轮时长和练习轮数", 1),
                                  ("每轮 10 分钟，做 4 轮", "共 40 分钟", 2)):
        result = run_structured(client, student, published, text, expected, events=events, calls=calls)
        plans.append({"outputs": result["outputs"], "tokens": result.get("total_tokens")})
    return plans


def verify_platform(platform, model, structured=False, combined=False, events=None, count_calls=False,
                    *, chat=False, mcp_calls=None, visit_jobs=None):
    def extra(http, call, teacher, student, params):
        measured = events if count_calls else None
        result = verify_model(http, call, student, params, model, measured)
        if structured:
            result["structured"] = verify_plans(http, call, teacher, student, params, model, measured)
        if combined:
            result["combined"] = verify_flow(http, call, teacher, student, params, events, model, count_model=count_calls)
        if chat:
            result["chat"] = verify_chat(http, call, teacher, student, params, measured, model)
        if mcp_calls is not None:
            from verify_native_extensions import verify_mcp
            result["mcp"] = verify_mcp(http, call, teacher, student, params, mcp_calls, measured, model)
        if visit_jobs is not None:
            from verify_native_extensions import verify_visit
            result["visit"] = verify_visit(http, call, teacher, student, params, mcp_calls, measured, visit_jobs, model)
        if count_calls:
            # 每一对初次执行和原单重放已经分别检查，另外核对总量，防止两次检查之间夹带请求。
            total = events.count("/v1/chat/completions")
            mcp = mcp_calls is not None
            visit = visit_jobs is not None
            require(total == 5 + 5 * structured + 4 * combined + 4 * chat + 4 * mcp + 3 * visit, "模型请求总量不符")
            replayed = 3 + 3 * structured + 2 * combined + 4 * chat + 2 * mcp + 3 * visit
            result["requests"] = {"modelCalls": total, "replayedRuns": replayed,
                                  "replayModelCalls": 0, "lessonCalls": events.count("/lesson")}
        return result

    with httpx.Client(base_url=platform.gateway_url + "/agent/api", timeout=90, trust_env=False) as client:
        result = verify(client, teacher_headers=platform.teacher_headers, check_grading=True,
                        extra=extra)
        return result["native"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=11434, help="127.0.0.1 上已启动的模型服务端口")
    parser.add_argument("--model", required=True, help="本机已有的模型名称")
    parser.add_argument("--structured", action="store_true", help="同时校验计划分类、参数提取和分支汇合")
    parser.add_argument("--combined", action="store_true", help="启动本机练习端点，验证六类优先节点的组合图")
    parser.add_argument("--chat", action="store_true", help="验证三轮问答、恢复与新会话的模型输入，自动计数")
    parser.add_argument("--mcp", action="store_true", help="启动本机课程目录，校验 Agent 的两次工具决策，自动计数")
    parser.add_argument("--visit", action="store_true",
                        help="配合 RUNNER_DOCUMENT_IMAGE 检查活动卡、脚本、MCP 与多轮对话的组合")
    parser.add_argument("--sdk", action="store_true", help="MCP 端使用已安装的官方 Python SDK")
    parser.add_argument("--count-calls", action="store_true", help="通过临时回环端口逐次核对真实模型请求与原单重放")
    args = parser.parse_args()
    args.mcp = args.mcp or args.visit
    image = os.environ.get("RUNNER_DOCUMENT_IMAGE", "")
    if args.visit and not re.fullmatch("sha256:[0-9a-f]{64}", image):
        parser.error("--visit 需要预先构建解析镜像并设置 RUNNER_DOCUMENT_IMAGE")
    if args.sdk and not args.mcp:
        parser.error("--sdk 需要同时指定 --mcp")
    args.count_calls = args.count_calls or args.chat or args.mcp
    if not 1 <= args.port <= 65535 or not args.model.strip():
        parser.error("模型名称或本机端口无效")
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as stack:
        directory = stack.enter_context(TemporaryDirectory(prefix="native-model-", dir=cache))
        jars, packages = snapshot_packages(ROOT / "agent-training-backend", Path(directory))
        assert_independent(jars)
        url, events = None, None
        if args.combined or args.count_calls:
            url, events = stack.enter_context(local_services(
                lesson_only=True, model_port=args.port if args.count_calls else None))
        model_url = url if args.count_calls else f"http://127.0.0.1:{args.port}"
        mcp, mcp_calls = {}, None
        if args.mcp:
            from verify_native_extensions import classroom_mcp
            mcp, mcp_calls = stack.enter_context(classroom_mcp(official=args.sdk))
        runner, visit_jobs = {}, None
        if args.visit:
            from verify_native_extensions import runner_server
            runner, visit_jobs = stack.enter_context(runner_server(image))
        platform = stack.enter_context(classroom_platform(
            jars, model_url=model_url, model_name=args.model, lesson_url=url if args.combined else None, **mcp, **runner))
        result = verify_platform(platform, args.model, args.structured, args.combined, events, args.count_calls,
                                 chat=args.chat, mcp_calls=mcp_calls, visit_jobs=visit_jobs)
        if args.mcp:
            result["mcp"]["officialSdk"] = args.sdk
    print(json.dumps({"passed": True, "model": args.model, "results": result, "jarSha256": packages},
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
