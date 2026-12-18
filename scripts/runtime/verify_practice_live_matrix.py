"""真实模型验收。每次从自然语言开始，独立统计草稿、规则、参考图和正式交卷。"""

import argparse
import json
import os
import time
from collections import Counter
from contextlib import ExitStack
from datetime import datetime
from pathlib import Path
from tempfile import TemporaryDirectory
from uuid import UUID, uuid4

import httpx

from release_classroom_platform import ROOT, classroom_platform, snapshot_packages
from verify_ecnu_workflow import load_settings
from verify_practice_authoring import JOBS, api, publish_and_submit, register_student, wait_job

# 固定需求和独立的验收条件。不得用生成后的规则反过来挑选成功的题型。
TOPICS = {
    "sentiment": ("llm", "EQUALS", "用大语言模型判断虚构商品短评的情感，只输出正面、负面或中性，按完整标签判分，三类各一例。"),
    "json": ("llm", "JSON_EQUALS", "从虚构简历提取姓名和专业，输出 JSON 对象，字段为 name 和 major，缺失写未知。按 JSON 结构和值判分。"),
    "branch": ("if-else", "EQUALS", "考察条件分支，客服消息含退款分到售后，含快递分到物流，其余转人工，要核验实际分支。"),
    "iteration": ("iteration llm", "JSON_EQUALS", "考察迭代节点。逗号分隔两条明确的满意或不满意评价，逐条判断，返回有序 JSON 字符串数组，核验迭代。"),
    "proofread": ("loop tool", "EQUALS", "考察循环，用逐处审校工具每轮改一处错字，完成就退出，核验循环。包含己经和迫不急待。"),
    "rounds": ("loop llm", "EQUALS", "考察固定两轮的模型循环，每轮在输入末尾追加一个星号 *，只输出最终文本，要求核验循环，模型调用上限为 2。"),
    "pipeline": ("tool template-transform", "EQUALS", "多步工作流接收姓名 name 和班级 group，先用工具去掉姓名首尾空格，再用模板拼接班级和姓名，输出 cleanName 和 message 两个字段，逐字段判分。"),
    "template": ("template-transform", "EQUALS", "只用文本模板给每条留言加上固定前缀“已收到：”，原样保留其余文字，精确匹配。"),
    "words": ("llm", "CONTAINS EXCLUDES", "用模型将活动通知压缩成一句提醒，按关键词评分，每例必须包含活动名和日期且排除错误地点，提供示范答案。"),
    "semantic": ("llm", "SEMANTIC", "大语言模型总结简短会议纪要，保留决议、负责人和截止日，允许等价措辞，给参考答案并用语义评审判分。"),
    "knowledge": ("knowledge-retrieval llm", "EQUALS", "用所选共享资料出一道知识库问答，查不同场馆开放日，要求实际检索，只回答周几。"),
    "stock": ("tool", "EQUALS", "用单个工具查询图书馆动态库存，问题含书名，原样返回查询结果，模拟两本虚构书，核验工具目标并扩充隐藏用例。"),
    "room": ("tool", "EQUALS", "用单个工具预约会议室，模拟两个不同时段，直接回答工具原文。核验预约后的状态和工具目标，扩充隐藏用例。"),
    "order": ("tool", "EQUALS", "模拟取消订单，单个工具按订单号操作，只允许待发货订单取消，直接回答工具原文。核验终态和工具目标，扩充隐藏用例。"),
    "lookup": ("tool", "EQUALS", "用单个工具查模拟的校园社团活动地点表，直接返回地点。核验查询目标并生成数据变化的隐藏用例。"),
    "travel": ("agent", "EQUALS", "用 Agent 先根据城市查模拟天气，再按推荐场馆查询开放时间，按顺序输出天气、场馆和开放时间，用单空格分隔。核验工具关联并扩充隐藏用例。"),
    "extract": ("parameter-extractor template-transform", "EQUALS", "用参数提取节点从完整的虚构简历中提取姓名和专业，再用模板输出姓名|专业，必须核验参数提取节点。"),
    "paper": ("tool", "LIVE_RESULT", "输入 DOI，必须用 paper.title 查本次 Crossref 论文题名，按实时查询结果判题。输入用 10.1038/nature14539 和 10.1126/science.169.3946.669。"),
    "sun": ("agent", "LIVE_RESULT", "让 Agent 按用户问题查询杭州明天日出或南京明天日落的时间，按本次真实查询结果核对，返回 HH:mm。"),
    "geo": ("agent", "LIVE_RESULT", "让 Agent 先查杭州或南京坐标，再按该坐标查明天天气。必须核验两步工具调用和本次真实天气结果。"),
    "dialogue": ("llm", "EQUALS", "考察多轮对话。学生的模型先记住用户约定的取件地点，再在后续追问时只回答最新地点。每个用例至少一轮历史对话。"),
    "team": ("agent agent", "EQUALS", "用两个串联的 Agent 合作，第一个把工单分为水电或网络，第二个按类别只输出 W01 或 N02。要求核验双智能体协作。"),
    "citation": ("knowledge-retrieval llm", "EQUALS RETRIEVED CITATION", "按已选手册查询开放日，输出星期和方括号内条款编号，核验召回原文、实际检索和对应引用。"),
    "notice": ("if-else", "EQUALS", "从已提取的多行通知附件正文中判断是否包含请提交，使用条件分支输出待办或知悉，核验分支。"),
}
SCENARIOS = {"stock", "room", "order", "lookup", "travel"}
ACTIONS = {"branch": "if-else", "iteration": "iteration", "proofread": "loop", "rounds": "loop",
           "knowledge": "knowledge-retrieval", "citation": "knowledge-retrieval", "team": "teamwork",
           "extract": "parameter-extractor", "notice": "if-else"}


def shared(call, platform):
    teacher = platform.teacher_headers
    owner = {"userId": call("POST", "/users/login", json=platform.teacher_credentials)["userId"]}
    base = "/knowledge/student/datasets"
    dataset = call("POST", base, teacher, params=owner, json={"name": "星河研习室", "sharedForGrading": True,
                   "settings": {"indexingTechnique": "economy"}})["datasetId"]
    docs = base + "/" + dataset + "/documents"
    material = "[R-01] 录音间每周二开放。\n[R-02] 阅读室每周四开放。\n[R-03] 天文馆每周六开放。"
    call("POST", docs + "/upload", teacher, params=owner, files={"file": ("hours.txt", material, "text/plain")})
    for _ in range(90):
        entries = call("GET", docs + "/uploads", teacher, params=owner)
        if entries and entries[0].get("syncStatus") == "READY":
            return dataset
        time.sleep(.5)
    raise RuntimeError("共享资料未就绪")


def evaluate(key, draft, rules):
    nodes = [n["data"]["type"] for n in draft["referenceGraph"]["graph"]["nodes"]]
    required, types, _ = TOPICS[key]
    cases = rules["cases"]
    visible = sum(c.get("sample") is not None for c in cases)
    eligible = 0 < visible < len(cases)
    for c in cases:
        eligible &= set(types.split()) <= {check["type"] for check in c["checks"]}
        if key in ACTIONS:
            eligible &= c.get("action") == ACTIONS[key]
        if key in SCENARIOS:
            env = c.get("scenario") or {}
            eligible &= env.get("kind") == key and env.get("evidence") is True and len(cases) >= 3
        if key == "pipeline":
            eligible &= {x.get("output") for x in c["checks"]} >= {"cleanName", "message"}
        if key == "dialogue":
            eligible &= bool(c.get("dialogue"))
        if key == "rounds":
            eligible &= rules["practice"].get("maxModels") == 2
        if key == "notice":
            eligible &= "\n" in c["inputs"]["question"]
    return dict(nodes=nodes, graph=Counter(required.split()) <= Counter(nodes),
                public=visible, rules=eligible, checks=sorted({x["type"] for c in cases for x in c["checks"]}))


def run_one(key, platform, client, call, student_id, student, dataset, row, debug):
    teacher = platform.teacher_headers
    text = TOPICS[key][2]
    if key not in SCENARIOS | {"sentiment"}:
        text += "生成一条公开样例和一条隐藏用例。"
    payload = dict(requestId=str(uuid4()), requirement=text, count=1)
    if key in {"knowledge", "citation"}:
        payload["datasetId"] = dataset
    j = call("POST", JOBS, teacher, json=payload)[0]
    report = wait_job(call, teacher, j, timeout=480)
    job = report["job"]
    # 只在一次性 PostgreSQL 中读取平台检查点。正式教师接口不暴露模型配置或生成提示。
    meta = json.loads(platform.database.sql(
        f"select json_build_object('kind',progress#>>'{{spec,kind}}','feedback',progress#>>'{{correction,feedback}}') "
        f"from practice_authoring_job where id='{UUID(j['id'])}'".encode()))
    row.update(status=job["status"], message=job.get("message"), stage=job["stage"], **meta,
               draft=bool(job.get("taskId")), cases=job["total"], passed=job["passed"], repaired=job["repaired"],
               initial=sum(a["result"]["status"] == "PASSED" for a in report["answers"]))
    if not row["draft"]:
        return
    task = job["taskId"]
    editor = "/task/manage/" + task
    draft = call("GET", editor, teacher)
    rules = call("GET", editor + "/generic-grading", teacher)
    row.update(evaluate(key, draft, rules))
    row["firstTrial"] = bool(row["rules"] and row["graph"] and row["cases"] > 0 and row["initial"] == row["cases"])
    if key in SCENARIOS:
        row["countMatches"] = row["cases"] >= 3
    elif key == "sentiment":
        row["countMatches"] = row["cases"] == 3
    else:
        row["countMatches"] = row["public"] == 1 and row["cases"] == 2
    # 同一反例可能只在某一条隐藏用例被拦截，保留按题汇总的结果供审核。
    attempts = report["retryAnswers"] if job["repaired"] else report["answers"]
    probes = [p for entry in attempts for p in entry.get("probes", [])]
    row["probesPassedAll"] = sorted(code for code in {p["code"] for p in probes}
                                    if len(attempts) == row["cases"] and all(
                                        any(p["code"] == code and p["status"] == "PASSED" for p in a.get("probes", []))
                                        for a in attempts))
    # 合成题诊断材料只保留在本机忽略目录，不写入可提交的汇总。
    (debug / (key + ".json")).write_text(json.dumps(
        dict(cases=rules["cases"], description=draft.get("description"), inputFormat=rules["practice"].get("inputFormat"),
             outputFormat=rules["practice"].get("outputFormat"), analysis=report.get("analysis"),
             attempts=[a["result"] for a in report["answers"]], retry=[a["result"] for a in report["retryAnswers"]]),
        ensure_ascii=False, indent=2), encoding="utf-8")
    if job["status"] == "PASSED" and row["rules"] and row["graph"]:
        row["trial"] = True
        publish_and_submit(client, call, teacher, student_id, student, task, job["total"])
        row["submitted"] = True


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--live", required=True, action="store_true", help="调用校方真实模型并消耗额度")
    parser.add_argument("--postgres-bin", required=True)
    parser.add_argument("--only", nargs="+", choices=TOPICS, default=list(TOPICS))
    args = parser.parse_args()
    settings = load_settings(ROOT / ".env", os.environ)
    os.environ.pop("ECNU_API_KEY", None)
    directory = ROOT / "output" / "practice-live" / datetime.now().strftime("%Y%m%d-%H%M%S")
    directory.mkdir(exist_ok=False, parents=True)
    print("模型", settings.chat, "结果", directory, flush=True)
    rows = []
    with ExitStack() as stack:
        temp = stack.enter_context(TemporaryDirectory(prefix="practice-matrix-", dir=ROOT / ".cache"))
        jars, _ = snapshot_packages(ROOT / "agent-training-backend", Path(temp))
        platform = stack.enter_context(classroom_platform(jars, postgres_bin=args.postgres_bin, campus=settings))
        client = stack.enter_context(httpx.Client(base_url=platform.gateway_url + "/agent/api", timeout=160, trust_env=False))
        call = api(client)
        student_id, student = register_student(call)
        dataset = shared(call, platform) if set(args.only) & {"knowledge", "citation"} else None
        for key in args.only:
            row = {"topic": key}
            print("开始", key, flush=True)
            start = time.monotonic()
            try:
                run_one(key, platform, client, call, student_id, student, dataset, row, directory)
            except (KeyError, TypeError, AttributeError, ValueError):
                raise
            except Exception as error:
                row["error"] = type(error).__name__ + (str(error)[:120] if isinstance(error, (AssertionError, RuntimeError)) else "")
            row["seconds"] = round(time.monotonic() - start, 1)
            print(row, flush=True)
            rows.append(row)
            (directory / "summary.json").write_text(json.dumps({"model": settings.chat, "results": rows},
                ensure_ascii=False, indent=2), encoding="utf8")
    for metric in ("draft", "rules", "graph", "countMatches", "firstTrial", "trial", "submitted"):
        print(metric, sum(bool(r.get(metric)) for r in rows), "/", len(rows))
    return int(not all(r.get("submitted") for r in rows))


if __name__ == "__main__":
    raise SystemExit(main())
