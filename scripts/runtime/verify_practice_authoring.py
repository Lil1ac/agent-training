"""在全新六服务环境中验证出题、试评、修正、教师发布与学生交卷。--live 仅使用已配置的校方模型和虚构题目。"""

import argparse
import json
import os
import time
from contextlib import ExitStack
from pathlib import Path
from tempfile import TemporaryDirectory
from uuid import uuid4

import httpx

from release_classroom_platform import ROOT, classroom_platform, snapshot_packages
from verify_ecnu_workflow import load_settings
from verify_independent_workflow import run
from verify_practice import completion, fixture_model
from verify_training_task_config import register_student, require


JOBS = "/task/manage/practice/jobs"
ACTIVE = {"RUNNING", "QUEUED"}


def scenario(kind, title, tool, target, rows):
    return {
        "name": title, "description": "调用教学工具处理请求，返回工具结果。", "difficulty": "中等",
        "inputFormat": "输入查询或操作请求", "outputFormat": "直接返回工具结果",
        "workflow": {"kind": "tool", "tool": tool},
        "cases": [{"name": "常规", "mode": "environment", "public": True, "variants": True, "input": target,
                   "scenario": {"kind": kind, "target": target, "rows": rows, "evidence": True}}],
    }


def model(messages):
    prompt, question = (m["content"] for m in messages[:2])
    if "Agent OJ 出题助手" not in prompt:
        if "去掉末尾的一个字符" in prompt:
            return question[:-1]
        if "共享资料问答测试" in prompt:
            if "自习室周二开放" not in question:
                return "资料不足"
            return "周二" if "自习室" in question.split("问题")[-1] else "周四"
        return completion(messages)
    if "现在执行参考工作流修正" in prompt:
        if "修正漏判" in question:
            return {"analysis": "遗漏借期关键词，补足条件分支", "workflow": {
                "kind": "branch", "branches": [{"keywords": ["续借", "借期"], "answer": "借阅组"}], "fallback": "人工"}}
        return {"analysis": "参考流程符合题意，请核对教师预期。"}
    if "格式纠正验收" in question:
        draft = scenario("lookup", "模拟地点索引", "data.lookup", "书吧", [
            {"key": "书吧", "value": "东区"}, {"key": "茶室", "value": "西区"}])
        # 第一次故意破坏协议。重试应携带平台生成的校验提示，不能把原始非法响应带回来。
        if "校验反馈" not in prompt or "不应透传的原始字段" in prompt + question:
            draft["workflow"]["不应透传的原始字段"] = True
        return draft
    if "模拟批次" in question:
        if "仅输出第 1 题" in prompt:
            return scenario("stock", "动态馆藏", "library.stock", "星河之书", [
                {"key": "星河之书", "value": "4", "place": "六楼"}, {"key": "月光之书", "value": "2", "place": "二楼"}])
        if "仅输出第 2 题" in prompt:
            return scenario("room", "时段预约", "room.book", "明天青竹厅14点", [
                {"key": "明天青竹厅14点", "value": "空闲"}, {"key": "明天红枫厅15点", "value": "已预约"}])
        return scenario("order", "订单取消", "order.cancel", "A1024", [
            {"key": "A1024", "value": "待发货"}, {"key": "B2048", "value": "已取消"}])
    if "修正漏判" in question:
        draft = completion(messages)
        draft["workflow"]["branches"][0]["keywords"] = ["续借"]
        return draft
    if "共享问答" in question:
        if "自习室周二开放" not in question or "书吧周四开放" not in question:
            return {"unsupported": True}
        return {"name": "开放日问答", "description": "根据共享资料查询开放日", "difficulty": "简单",
                "inputFormat": "场馆名", "outputFormat": "星期几",
                "workflow": {"kind": "knowledge", "instruction": "共享资料问答测试，按实际资料答开放日"},
                "cases": [{"name": place, "public": i == 0, "input": place,
                           "expected": day, "mode": "text", "action": "knowledge-retrieval"}
                          for i, (place, day) in enumerate([("自习室", "周二"), ("书吧", "周四")])]}
    if "动态旅行" in question:
        plan = scenario("travel", "动态旅行", "travel.weather", "苏州", [
            {"key": "苏州", "value": "晴", "place": "拙政园", "time": "07:30"},
            {"key": "杭州", "value": "小雨", "place": "云山馆", "time": "08:30"}])
        plan["workflow"] = {"kind": "agent", "tools": ["travel.weather", "travel.hours"],
                            "instruction": "用城市查询天气，再用推荐场馆查询开放时间，输出天气 场馆 时间"}
        return plan
    if "自定义查表" in question:
        return scenario("lookup", "自定义查表", "data.lookup", "餐厅", [
            {"key": "餐厅", "value": "一楼"}, {"key": "办公室", "value": "二楼"}])
    if "多步问候" in question:
        return {
            "name": "多步问候", "description": "按姓名和城市问候", "inputFormat": "姓名和城市", "outputFormat": "姓名与问候",
            "workflow": {"kind": "pipeline", "inputs": ["name", "city"], "steps": [
                {"kind": "tool", "tool": "text.trim", "from": ["name"], "as": "clean"},
                {"kind": "template", "template": "{{clean}}到{{city}}", "from": ["clean", "city"], "as": "msg"}],
                         "outputs": {"greeting": "msg", "person": "clean"}},
            "cases": [{"name": city, "public": i == 0, "mode": "outputs", "inputs": {"name": " " + name, "city": city},
                       "expected": {"greeting": name + "到" + city, "person": name}}
                      for i, (name, city) in enumerate([("小明", "北京"), ("小兰", "杭州")])]}
    if "逐项判断" in question:
        return {"name": "反馈分析", "description": "逐项判断", "inputFormat": "逗号分隔", "outputFormat": "字符串数组",
                "workflow": {"kind": "iteration", "instruction": "只输出情感极性", "limit": 4},
                "cases": [{"name": "正负", "public": True, "input": "满意,差", "expected": ["正面", "负面"],
                           "mode": "json", "action": "iteration"},
                          {"name": "事实", "public": False, "input": "今天到货", "expected": ["中性"],
                           "mode": "json", "action": "iteration"}]}
    if "固定轮数" in question:
        return {"name": "固定轮数", "description": "每轮取上轮文本并去掉最后一个字符，共两轮",
                "inputFormat": "短文本", "outputFormat": "去掉最后两个字符",
                # 协议替身每次回执为 10 个输入和 5 个输出 Token，恰好达到上限时可通过。
                "limits": {"maxModels": 2, "maxTokens": 29 if "超预算" in question else 30},
                "workflow": {"kind": "loop", "limit": 2, "instruction": "去掉末尾的一个字符"},
                "cases": [{"name": f"例{i}", "public": i == 0, "input": text, "expected": text[:-2],
                           "mode": "text", "action": "loop"} for i, text in enumerate(["甲乙丙", "春夏秋冬"])]}
    if "逐处修改" in question:
        return {"name": "逐处修改", "description": "纠正常见错误", "inputFormat": "稿件", "outputFormat": "修正后的稿件",
                "workflow": {"kind": "loop", "limit": 4},
                "cases": [{"name": "单处", "public": True, "input": "己经", "expected": "已经", "mode": "text", "action": "loop"},
                          {"name": "两处", "public": False, "input": "按步就班，己经",
                           "expected": "按部就班，已经", "mode": "text", "action": "loop"}]}
    return completion(messages)


def api(client):
    def call(method, path, headers=None, *, reject=False, **kwargs):
        response = client.request(method, path, headers=headers, **kwargs)
        body = response.json()
        if reject:
            require(response.status_code in {400, 403, 404, 409} or body.get("status") == "error",
                    f"应拒绝 {method} {path}")
            return
        require(response.status_code == 200, f"{method} {path} HTTP {response.status_code}")
        if method == "GET" and path.startswith(JOBS):
            require("no-store" in response.headers.get("cache-control", ""), "教师试评信息不得被缓存")
        if "code" not in body:
            return body
        require(body.get("code") == 200, f"{method} {path} 业务错误 {body.get('code')}")
        return body["data"]
    return call


def wait_job(call, teacher, job, timeout=300):
    deadline = time.monotonic() + timeout
    while True:
        report = call("GET", JOBS + "/" + job["id"], teacher)
        if report["job"]["status"] not in ACTIVE:
            return report
        require(time.monotonic() < deadline, "试评超时")
        time.sleep(.5)


def publish_and_submit(client, call, teacher, student_id, student, task, expected_cases):
    editor = "/task/manage/" + task
    draft = call("GET", editor, teacher)
    require(draft["publishStatus"] == "DRAFT" and not draft.get("publishedVersionId"), "试评后不能自动发布")
    rules = call("GET", editor + "/generic-grading", teacher)
    require(len(rules["cases"]) == expected_cases, "试评与实际用例不一致")
    check_url = editor + "/generic-grading/verification"
    call("GET", check_url, student, reject=True)
    before = call("GET", check_url, teacher)
    require(not before["published"] and not before["sameChecks"] and len(before["draft"]) == expected_cases
            and all(t["status"] == "PASSED" and t["checkedAt"] for t in before["draft"]),
            "当前草稿的后台试评凭据不完整")
    call("POST", editor + "/publish", teacher)
    after = call("GET", check_url, teacher)
    require(after["sameChecks"] and after["published"] == before["draft"] == after["draft"],
            "已发布版本未匹配后台试评凭据")
    paper = call("GET", "/task/" + task, student)
    if rules["practice"].get("maxTokens"):
        require(paper["practice"]["settings"]["maxTokens"] == rules["practice"]["maxTokens"],
                "发布后丢失 Token 预算")
    require(not paper.get("referenceGraph") and "scenario" not in json.dumps(paper)
            and "月光之书" not in str(paper), "学生题面泄露私有数据")
    sample = paper["practice"]["samples"][0]
    graph = {"graph": {**draft["referenceGraph"]["graph"], "flowVersion": "training.flow/1"}}
    for node in graph["graph"]["nodes"]:
        if node["data"]["type"] == "knowledge-retrieval":
            # 学生在题库画布选择题目公开绑定的共享资料。
            node["data"]["dataset_id"] = paper["practice"]["datasetId"]
    answer = {"versionId": paper["publishedVersionId"], "graph": graph, "source": "starter"}
    url = "/lab/practice/" + task
    result = call("POST", url + "/samples/" + str(sample["index"]), student, json=answer)
    require(result["status"] == "PASSED", "公开样例失败")
    run_id, _ = run(client, student, {"userId": student_id, "taskId": task, "requestId": str(uuid4()),
                                      "inputs": sample["inputs"], "graph": graph})
    answer["runId"] = run_id
    call("POST", url + "/submit", student, json=answer)
    deadline = time.monotonic() + 150
    while True:
        report = call("GET", "/lab/practice/history/" + run_id, student)
        if report["attempt"]["status"] not in {"PENDING", "RUNNING"}:
            require(report["attempt"].get("score") == 100, "学生正式评测未通过")
            require("scenario" not in json.dumps(report) and "月光之书" not in str(report), "学生报告泄露隐藏数据")
            break
        require(time.monotonic() < deadline, "正式评测超时")
        time.sleep(.5)
    print("显式发布、学生公开样例与正式交卷通过", flush=True)

def verify(client, platform, live):
    teacher = platform.teacher_headers
    call = api(client)
    student_id, student = register_student(call)
    call("GET", JOBS, student, reject=True)

    def generate(text, count=1, **extra):
        request = dict(requestId=str(uuid4()), requirement=text, count=count, **extra)
        call("POST", JOBS, student, json=request, reject=True)
        jobs = call("POST", JOBS, teacher, json=request)
        repeat = call("POST", JOBS, teacher, json=request)
        require(len(jobs) == count and [j["id"] for j in jobs] == [j["id"] for j in repeat], "重复创建了出题任务")
        listed = {item["id"] for item in call("GET", JOBS, teacher)}
        require(all(item["id"] in listed for item in jobs), "教师重新打开队列未找到已提交任务")
        results = []
        for item in jobs:
            call("GET", JOBS + "/" + item["id"], student, reject=True)
            report = wait_job(call, teacher, item)
            j = report["job"]
            print("job", j["ordinal"], j["status"], j["stage"], j["passed"], "/", j["total"],
                  "repaired", j["repaired"], j.get("message"), flush=True)
            require(j["status"] == "PASSED" and j["total"] >= 2 and not j["stale"], "题目需复核")
            results.append(report)
        return results

    if live:
        requirement = ("请出一道图书馆动态馆藏查询练习。学生把包含书名的问题原样交给 library.stock 工具，"
                       "直接返回完整结果，不使用大模型改写。用动态库存环境提供一条公开种子和自动隐藏变体，核验工具使用。"
                       "使用虚构书名，至少两本书。")
        report = generate(requirement)[0]
        task = report["job"]["taskId"]
        rules = call("GET", "/task/manage/" + task + "/generic-grading", teacher)
        require(all(c.get("scenario", {}).get("kind") == "stock" for c in rules["cases"]), "未按要求生成动态环境")
        publish_and_submit(client, call, teacher, student_id, student, task, len(rules["cases"]))
        return
    batch = generate("模拟批次，动态馆藏、时段预约和订单取消各一题。", 3)
    for report in batch:
        results = report["answers"]
        caught = {p["code"] for entry in results for p in entry["probes"] if p["status"] == "FAILED"}
        require({"fixed-argument", "constant", "ignore-result", "memorize"} <= caught, f"错误解法未拦截 {caught}")
        publish_and_submit(client, call, teacher, student_id, student, report["job"]["taskId"], len(results))
    repair = generate("修正漏判的图书馆咨询分流题。")[0]
    require(repair["job"]["repaired"] and repair["analysis"] and len(repair["retryAnswers"]) == 3
            and any(a["result"]["status"] == "FAILED" for a in repair["answers"]), "未能复现参考工作流修正")
    publish_and_submit(client, call, teacher, student_id, student, repair["job"]["taskId"], 3)
    for kind in ("多步问候", "逐项判断", "逐处修改", "固定轮数", "自定义查表", "动态旅行"):
        j = generate(kind)[0]["job"]
        publish_and_submit(client, call, teacher, student_id, student, j["taskId"], j["total"])

    fixed = generate("格式纠正验收")[0]["job"]
    require(not fixed["repaired"] and fixed["total"] == 3, "生成格式校验与参考图修正应区分记录")
    publish_and_submit(client, call, teacher, student_id, student, fixed["taskId"], fixed["total"])
    for requirement, status in [("格式纠正验收", "ERROR"), ("修正漏判的图书馆咨询分流题。", "REVIEW"),
                                ("固定轮数超预算", "REVIEW")]:
        request = dict(requestId=str(uuid4()), requirement=requirement, autoRepair=False)
        job = call("POST", JOBS, teacher, json=request)[0]
        blocked = wait_job(call, teacher, job)
        require(blocked["job"]["status"] == status and not blocked["retryAnswers"]
                and not blocked.get("analysis"), "关闭自动修正后仍重新调用模型")
        require("不应透传的原始字段" not in str(blocked), "报告泄露原始模型响应")
        if status == "ERROR":
            require(not blocked["job"].get("taskId"), "无效方案不能创建草稿")
        else:
            if "超预算" in requirement:
                require(all(any(c["code"] == "OJ:tokens" and c["status"] == "FAILED"
                                for c in a["result"]["checks"]) for a in blocked["answers"]),
                        "超出 Token 上限应产生可核验的失败证据")
            task = "/task/manage/" + blocked["job"]["taskId"]
            proofs = call("GET", task + "/generic-grading/verification", teacher)
            require(any(t["status"] == "NOT_PASSED" for t in proofs["draft"]) and not proofs["published"],
                    "失败试评未在发布检查中标明")
            call("POST", task + "/publish", teacher, reject=True)
            require(call("GET", task, teacher)["publishStatus"] == "DRAFT", "失败的参考图不能发布")
    print("格式纠正、关闭自动修正、Token 预算、原始响应隔离和失败发布拦截通过", flush=True)

    owner = {"userId": call("POST", "/users/login", json=platform.teacher_credentials)["userId"]}
    base = "/knowledge/student/datasets"
    dataset = call("POST", base, teacher, params=owner, json={"name": "合成开放日", "sharedForGrading": True,
                   "settings": {"indexingTechnique": "economy"}})["datasetId"]
    docs = base + "/" + dataset + "/documents"
    call("POST", docs + "/upload", teacher, params=owner, files={"file": (
        "hours.txt", "自习室周二开放，书吧周四开放。", "text/plain")})
    deadline = time.monotonic() + 45
    while True:
        entries = call("GET", docs + "/uploads", teacher, params=owner)
        if entries and entries[0].get("syncStatus") == "READY":
            break
        require(time.monotonic() < deadline, "共享资料索引未就绪")
        time.sleep(.5)
    j = generate("共享问答", datasetId=dataset)[0]["job"]
    publish_and_submit(client, call, teacher, student_id, student, j["taskId"], j["total"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--live", action="store_true", help="明确使用校方模型，仅发送虚构教学任务")
    parser.add_argument("--postgres-bin")
    args = parser.parse_args()
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as stack:
        options = {}
        if args.live:
            campus = load_settings(ROOT / ".env", os.environ)
            os.environ.pop("ECNU_API_KEY", None)
            options["campus"] = campus
            print("校方模型", campus.chat, flush=True)
        else:
            options["model_url"] = stack.enter_context(fixture_model(model))
        temp = stack.enter_context(TemporaryDirectory(prefix="practice-jobs-", dir=cache))
        jars, _ = snapshot_packages(ROOT / "agent-training-backend", Path(temp))
        platform = stack.enter_context(classroom_platform(jars, postgres_bin=args.postgres_bin, **options))
        client = stack.enter_context(httpx.Client(base_url=platform.gateway_url + "/agent/api", timeout=160, trust_env=False))
        verify(client, platform, args.live)
    print("后台出题验收通过", "校方真实模型" if args.live else "本机协议替身")


if __name__ == "__main__":
    main()
