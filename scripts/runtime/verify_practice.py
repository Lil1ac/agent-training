"""隔离验收 Agent 题库。真实六服务与数据库，模型协议使用回环替身，不读取已有任务或凭据。"""

import argparse
import json
import re
import subprocess
import threading
import time
from contextlib import contextmanager
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from tempfile import TemporaryDirectory
from uuid import uuid4

import httpx

from release_classroom_platform import ROOT, classroom_platform, snapshot_packages
from verify_independent_workflow import local_services, run
from verify_training_task_config import register_student, require


def completion(messages):
    # 仅实现本轮合成输入的模型协议。Agent 必须真实收到平台工具的观察才能回答。
    prompt = messages[0]["content"]
    question = messages[1]["content"]
    if "Agent OJ 出题助手" in prompt:
        if "现在执行参考工作流修正" in prompt:
            return {"analysis": "请教师核对场馆时间约束，保留原工作流。"}
        if "批量环境验收" in question:
            stock = "仅输出第 1 题" in prompt
            return {
                "name": "馆藏批量验收" if stock else "会议室批量验收",
                "description": "使用教学工具完成请求，并返回工具原始结果。", "difficulty": "简单",
                "inputFormat": "请求文本", "outputFormat": "原始结果",
                "workflow": {"kind": "tool", "tool": "library.stock" if stock else "room.book"},
                "cases": [{"name": "常规请求", "input": "查询《海风》" if stock else "预约青竹厅14点", "public": True,
                           "mode": "environment", "variants": True, "scenario": {
                               "kind": "stock" if stock else "room", "target": "海风" if stock else "青竹厅14点", "evidence": True,
                               "rows": [{"key": "海风", "value": "4", "place": "一楼"}, {"key": "木兰", "value": "0", "place": "二楼"}]
                               if stock else [{"key": "青竹厅14点", "value": "空闲"}, {"key": "青竹厅15点", "value": "已预约"}]}}],
            }
        # 出题提示也含工具名，必须先于下方的 Agent 协议匹配。参考图和判题规则交给平台编译、试评。
        if "必须调用外部脚本" in question:
            return {"unsupported": True}
        if "旅行规划" in question:
            # 故意提供一份自洽但与工具数据冲突的计划，验证试评能否发现错误，而非拿参考图输出覆盖答案。
            time_hint = "09:30" if "模拟错误时间" in question else "09:00"
            return {
                "name": "旅行规划与场馆查询",
                "description": "查天气后根据推荐场馆查询开放时间。只问天气时只返回天气。",
                "difficulty": "中等", "tags": ["智能体", "工具调用"],
                "inputFormat": "question 是城市出行问题。", "outputFormat": "answer 包含天气、场馆和开放时间。",
                "workflow": {"kind": "agent", "tools": ["travel.weather", "travel.hours"],
                             "instruction": "使用 travel.weather 查天气。仅问天气时只答天气。"
                                            "规划行程时再用 travel.hours 查推荐场馆，回答天气、地点和时间。"},
                "cases": [
                    {"name": "苏州行程", "input": "去苏州玩一天", "public": True, "mode": "words",
                     "expected": "晴 拙政园 07:30", "include": ["晴", "拙政园", "07:30"], "exclude": ["小雨"],
                     "action": "tools:travel.weather,travel.hours"},
                    {"name": "杭州行程", "input": "帮我规划杭州一日游", "public": False, "mode": "words",
                     "expected": "小雨 浙江省博物馆 " + time_hint, "include": ["小雨", "浙江省博物馆", time_hint],
                     "action": "any-tool"},
                    {"name": "只问天气", "input": "南京天气如何？", "public": False, "mode": "semantic",
                     "expected": "小雨", "criterion": "按参考答案核对天气", "action": "tool:travel.weather"},
                ],
            }
        only_public = "只生成公开样例" in question
        return {
            "name": "图书馆咨询分流",
            "description": "使用条件分支，咨询中包含“续借”或“借期”时返回“借阅组”，其他咨询返回“人工”。",
            "difficulty": "简单", "tags": ["条件分支", "意图识别"],
            "inputFormat": "question 是一条图书馆咨询。",
            "outputFormat": "answer 只返回借阅组或人工。",
            "hints": ["使用包含运算符，将两个条件设置为任一满足。"],
            "workflow": {"kind": "branch", "branches": [{"keywords": ["续借", "借期"], "answer": "借阅组"}],
                         "fallback": "人工"},
            "cases": [
                {"name": "续借咨询", "input": "我的书可以续借吗？", "public": True,
                 "mode": "text", "expected": "借阅组", "action": "if-else"},
                {"name": "借期咨询", "input": "请问借期有几天？", "public": only_public,
                 "mode": "text", "expected": "借阅组", "action": "if-else"},
                {"name": "场馆咨询", "input": "阅览室几点开门？", "public": only_public,
                 "mode": "text", "expected": "人工", "action": "if-else"},
            ],
        }
    if "judgments" in prompt:
        # 只验证批量评审标准、逐行参考答案和证据编号的传递，不模拟真实语义理解。
        judgments = []
        for item in json.loads(question)["items"]:
            evidence, output = next(iter(item["output"].items()))
            matched = item["criterion"] in {"按参考答案核对地点", "按参考答案核对天气"} and output == item["referenceText"]
            judgments.append({"code": item["code"], "status": "PASSED" if matched else "FAILED",
                              "message": "按本机样例核对", "evidence": evidence})
        return {"judgments": judgments}
    if "取件登记" in prompt:
        if not messages[-1]["content"].startswith("我去哪里"):
            return "已记录"
        requests = [item["content"] for item in messages[1:-1] if item["role"] == "user"]
        return re.sub(r"^(改到|取件地点为)", "", requests[-1]) if requests else "无历史"
    if "工单分类员" in prompt:
        return {"type": "final", "text": "水务" if "漏水" in question else "电务" if "断电" in question else "咨询"}
    if "派单员" in prompt:
        return {"type": "final", "text": {"水务": "W01", "电务": "E02", "咨询": "C03"}.get(question, "无分类")}
    if "研习室手册" in prompt:
        place = question.split("问题\n")[-1].split("哪天")[0]
        record = re.search(r"\[(R-\d+)\]\s*" + re.escape(place) + r"每(周.)开放", question)
        return record.group(2) + " [" + record.group(1) + "]" if record else "无证据"
    # 末轮运行协议会移除工具清单，模型替身须依据实际观察回答。
    observed = messages[-1]["content"]
    lookup = observed.startswith("工具观察数据\n") and json.loads(observed.split("\n")[1]).get("name") in {
        "sun.rise", "sun.set", "geo.locate", "geo.weather"}
    if lookup or "sun.rise" in prompt or "geo.locate" in prompt:
        last = messages[-1]["content"]
        if last.startswith("工具观察数据\n"):
            result = json.loads(last.split("\n")[1])
            value = result["result"]["text"]
            if result["name"] == "geo.locate" and "天气" in question and "geo.weather" in prompt:
                return {"type": "tool", "name": "geo.weather", "arguments": {"text": value}}
            return {"type": "final", "text": value}
        if "geo.locate" in prompt:
            tool = "geo.locate"
        elif "日出" in question:
            tool = "sun.rise"
        elif "日落" in question and "sun.set" in prompt:
            tool = "sun.set"
        else:
            return {"type": "final", "text": "你好"}
        return {"type": "tool", "name": tool, "arguments": {"text": question}}
    if "请把输入分到一个类别" in prompt:
        return {"class_id":"refund" if "退款" in question else "other"}
    if "把这句话改写得更礼貌" in prompt:
        return "请问" + question
    if "信息抽取器" in prompt:
        if "提取报名人姓名" in prompt:
            return {"name":"周一"}
        parts = dict(re.findall(r"(姓名|专业|岗位)[：=]([^，；,;]+)", question))
        return {"name": parts["姓名"], "major": parts["专业"], "role": parts["岗位"]}
    if "library.stock" in prompt or "travel.weather" in prompt:
        last = messages[-1]["content"]
        if last.startswith("工具观察数据\n"):
            observation = json.loads(last.split("\n")[1])
            text = observation["result"]["text"]
            if observation["name"] == "travel.weather" and text != "未收录":
                if "天气" in question:
                    text = text.split("，")[0]
                elif "travel.hours" in prompt:
                    return {"type": "tool", "name": "travel.hours", "arguments": {"text": text.split("推荐")[1]}}
            if observation["name"] == "travel.hours":
                first = json.loads(messages[3]["content"].split("\n")[1])
                text = first["result"]["text"].split("，")[0] + " " + text
            return {"type": "final", "text": text}
        if "travel.weather" in prompt:
            tool = "travel.weather"
        elif "《" in question:
            tool = "library.stock"
        elif "借" in question and "library.policy" in prompt:
            tool = "library.policy"
        else:
            return {"type": "final", "text": "你好"}
        return {"type": "tool", "name": tool, "arguments": {"text": question}}
    text = question.split("但")[-1]
    if re.search("不满意|差|失望|太乱|破损", text):
        answer = "负面"
    elif re.search("喜欢|满意|精致|很棒|推荐", text):
        answer = "正面"
    else:
        answer = "中性"
    return answer if "只输出" in prompt else "情感是" + answer


@contextmanager
def fixture_model(answer_fn=completion):
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path.startswith("/works/"):
                doi = self.path[len("/works/"):]
                if "unlisted" in doi or "missing" in doi:
                    self.send_error(404)
                    return
                self.send_json({"message": {"DOI": doi, "title": ["Paper: " + doi]}})
                return
            if self.path.startswith("/v1/get?"):
                key = int(self.path.split("=")[1].split("&")[0])
                city = {1808926: "杭州", 1886760: "苏州", 1799962: "南京", 1796236: "上海",
                        1816670: "北京", 1809858: "广州"}[key]
                self.send_json({"name": city, "id": key, "latitude": 30 + key % 9 / 10,
                                "longitude": 120 + key % 30 / 10, "country_code": "CN"})
                return
            if not self.path.startswith("/v1/forecast?"):
                self.send_error(404)
                return
            today = datetime.now(timezone(timedelta(hours=8))).date()
            code = 0 if "latitude=31.2989" in self.path else 61
            tomorrow = str(today + timedelta(days=1))
            self.send_json({"daily": {"time": [str(today), tomorrow], "weather_code": [3, code],
                                      "sunrise": [None, tomorrow+"T06:42"], "sunset": [None, tomorrow+"T17:03"]}})

        def send_json(self, reply):
            body = json.dumps(reply).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_POST(self):
            size = int(self.headers.get("Content-Length", 0))
            if self.path != "/v1/chat/completions" or not 0 < size <= 1048576:
                self.send_error(400)
                return
            data = json.loads(self.rfile.read(size))
            answer = answer_fn(data["messages"])
            reply = answer if isinstance(answer, str) else json.dumps(answer, ensure_ascii=False)
            body = json.dumps({"choices": [{"message": {"role": "assistant", "content": reply}}],
                               "usage": {"prompt_tokens": 10, "completion_tokens": 5}}).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *args):
            pass

    with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            yield f"http://127.0.0.1:{server.server_port}"
        finally:
            server.shutdown()
            thread.join()


def open_browser(platform, ids, teacher_id, student_id, student, preview):
    # 两个身份仅供本轮临时实例使用。经标准输入交给独立浏览器上下文，避免出现在链接或命令行中。
    users = {role: {"role": role, "userId": actor, "token": headers["Authorization"].removeprefix("Bearer ")}
             for role, actor, headers in (("teacher", teacher_id, platform.teacher_headers),
                                          ("student", student_id, student))}
    params = {"gateway": platform.gateway_url, "users": users, "ids": ids, "preview": preview}
    subprocess.run(["node", str(ROOT / "scripts/runtime/playwright/verify_practice.cjs")],
                   input=json.dumps(params).encode(), check=True, timeout=None if preview == "interactive" else 240)


def verify_public_lab(call, student_id, student, teacher, other, task, paper):
    # 直接运行学生页面实际使用的示例图，避免浏览器选单和后端编译器悄悄分叉。
    source = """
      import { labExample, loopCases } from './agent-training-web/src/views/practice/labExamples.ts'
      const examples = ['file','start','end','answer','if-else','variable-aggregator','tool','code','list-operator',
        'template-transform','loop','loop-start','loop-end','assigner','iteration','iteration-start',
        'llm','parameter-extractor','question-classifier','agent','http-request']
      const model={mode:'chat',name:'ecnu-plus',provider:'platform',completion_params:{temperature:0.1,max_tokens:512}}
      const graphs = Object.fromEntries(examples.map(name=>[name,labExample(name,model,null,{endpoint:'demo'})]))
      graphs['loop-end'].variants = loopCases
      console.log(JSON.stringify(graphs))
    """
    samples = json.loads(subprocess.check_output(
        ["node", "--experimental-strip-types", "--input-type=module", "-e", source], cwd=ROOT))
    base = "/lab/practice/" + task
    version = paper["publishedVersionId"]
    text = "活动通知：回执截止周五。"
    for role in (student, teacher):
        extracted = call("POST", "/knowledge/student/extract-text", role, files={"file": ("notice.txt",text,"text/plain")})
        require(extracted["text"] == text and extracted["pages"] == 1, "原件正文提取不完整")
    original = call("POST", "/lab/experiment/run/upload-file", student, data={"userId":student_id, "taskId":task},
                    files={"file": ("notice.txt",text,"text/plain")})
    for kind, graph in samples.items():
        inputs = {"question": {"attachmentId": original["id"]} if kind=="file" else graph["example"]}
        if kind=="loop-end":
            inputs["preserve"]=True
        response = call("POST", base + "/sandbox", student, json={"versionId":version,
                        "graph": graph["graph"], "inputs":inputs})
        if kind=="file":
            require(response["outputs"]["answer"] == text,"附件实验没有真实读取正文")
        if kind=="loop-end":
            # 同一张图只换输入，核对显式退出、正常条件和轮次上限，且上限不会错误标为已完成。
            values = graph["variants"]
            require(response["outputs"] == {"answer": values[0]["text"],"loop_round":1,"exit":"break"},
                    "需要保留的原文被改写或未显式退出")
            for item, rounds, reason in [(values[1], 2, "condition"), (values[2], 4, "limit")]:
                observed=call("POST",base + "/sandbox",student,json={"versionId":version,
                       "graph":graph["graph"],"inputs":{"question":item["text"],"preserve":item["preserve"]}})["outputs"]
                require(observed["loop_round"]==rounds and observed["exit"]==reason,
                        "超过轮数或满足条件时没有明确区分退出原因")
        if kind=="http-request":
            require(response["outputs"]["status_code"] == 200 and json.loads(response["outputs"]["answer"])["keyword"]=="天气","HTTP 参数未传给教学服务")
        require(response["succeeded"] and response["usage"].get("replay"), f"{kind} 独立实验失败")
    require("solutionGraph" in paper["practice"]["settings"] and not paper.get("referenceGraph"), "公开题解投影错误")
    answer = {"versionId": version, "source": "solution", "graph":paper["practice"]["settings"]["solutionGraph"]}
    sample = call("POST", base+"/samples/0", student, json=answer)
    require(sample["status"]=="PASSED" and sample["usage"]["replay"], "公开题解无法运行")
    call("POST",base+"/submit",student,json=answer,reject=True)
    edit = {"versionId":version,"revision":0,"graph":samples["loop"]["graph"],"note":"独立实验笔记"}
    draft = base+"/drafts/solution"
    require(call("PUT",draft,student,json=edit)["revision"]==1,"未保存题解副本")
    call("PUT",draft,student,json=edit,reject=True)
    require(not call("GET",draft,other,params={"versionId":version}).get("graph"),"草稿发生串读")
    require(call("GET",draft,student,params={"versionId":version})["note"]==edit["note"],"笔记未同步")
    entries=call("GET","/knowledge/practice-data",teacher)
    require(any(r["entry"]["subject"]=="活着" for r in entries), "查询目录未就绪")
    call("GET","/knowledge/practice-data",student,reject=True)
    print("21 个独立示例、文件解析、可编辑题解、草稿隔离与工具数据权限通过", flush=True)


def verify_extensions(call, teacher, teacher_id, student, model):
    base = "/task/manage/practice"
    call("GET", base + "/extensions", student, reject=True)
    examples = call("GET", base + "/extensions", teacher)
    require(len(examples) == 4, "进阶题模板不完整")
    for row in examples:
        code = row["code"]
        body = {"source": code, "provider": model["provider"], "model": model["model"]}
        if row.get("material"):
            owner = {"userId": teacher_id}
            datasets = "/knowledge/student/datasets"
            # 组合验收时浏览器已用同一教师导入过手册，接口用例独立建库以验证真实上传与索引。
            dataset = call("POST", datasets, teacher, params=owner, json={"name": f"研习室手册-{uuid4().hex[:8]}", "sharedForGrading": True,
                        "settings": {"indexingTechnique": "economy"}})["datasetId"]
            docs = datasets + "/" + dataset + "/documents"
            call("POST", docs + "/upload", teacher, params=owner,
                 files={"file": ("rooms.txt", row["material"], "text/plain")})
            until = time.monotonic() + 45
            while True:
                entries = call("GET", docs + "/uploads", teacher, params=owner)
                if entries and entries[0].get("syncStatus") == "READY":
                    break
                require(time.monotonic() < until, "共享资料索引未就绪")
                time.sleep(.5)
            body["datasetId"] = dataset
        task = call("POST", base, teacher, json=body)
        path = "/task/manage/" + task
        rules = call("GET", path + "/generic-grading", teacher)
        for entry in rules["cases"]:
            trial = call("POST", "/lab/generic-grading/" + task + "/preview", teacher, json={
                "testCase": entry, "practice": rules["practice"], "datasetId": rules.get("datasetId")})
            require(trial.get("status") == "PASSED", f"{code} 参考试评未通过 {entry['name']} {trial.get('checks')}")
        call("POST", path + "/publish", teacher)
        paper = call("GET", "/task/" + task, student)
        sample = paper["practice"]["samples"][0]
        graph = call("GET", path, teacher)["referenceGraph"]["graph"]
        if body.get("datasetId"):
            graph["nodes"][1]["data"]["dataset_id"] = body["datasetId"]
        answer = {"versionId": paper["publishedVersionId"], "source": "starter",
                  "graph": {"graph": {**graph, "flowVersion": "training.flow/1"}}}
        url = "/lab/practice/" + task + "/samples/" + str(sample["index"])
        actual = call("POST", url, student, json=answer)
        require(actual.get("status") == "PASSED", f"{code} 学生样例失败 {actual.get('checks')}")
        if code == "X2003":
            docs_page = call("GET","/knowledge/datasets/"+dataset+"/documents", teacher, params=owner)
            doc_id = docs_page["items"][0]["id"]
            source = """
              import { labExample } from './agent-training-web/src/views/practice/labExamples.ts'
              const [dataset,document]=process.argv.slice(-2)
              const samples=['knowledge-retrieval','document-extractor'].map(node=>labExample(node,{},dataset,{document,handbook:true}))
              console.log(JSON.stringify(samples))
            """
            experiments=json.loads(subprocess.check_output(
                ["node", "--experimental-strip-types", "--input-type=module", "-e", source,dataset,doc_id],cwd=ROOT))
            for index,spec in enumerate(experiments):
                graph_run=call("POST","/lab/practice/"+task+"/sandbox",student,json={
                    "versionId":paper["publishedVersionId"],"graph":spec["graph"],
                    "inputs":{} if index else {"question":spec["example"]}})
                require(graph_run.get("succeeded") and "录音间" in str(graph_run.get("outputs")),f"资料实验 {index} 未读取实际知识库")
            print("知识检索与文档提取实验读取了同一份共享资料",flush=True)
        if code in ("X2001","X2002"):
            if code == "X2001":
                graph["nodes"][1]["data"]["history_turns"] = 0
                require("已记录" not in str(sample.get("dialogue")), "不应暴露历史预期回答")
            else:
                graph["nodes"][2]["data"]["query"] = "水务"
            fail = call("POST", url, student, json=answer)
            target = "OJ:memory" if code == "X2001" else "OJ:action"
            require(fail.get("status") == "FAILED" and any(c["code"] == target and c["status"]=="FAILED"
                    for c in fail.get("checks",[])), f"{code} 未识别没有真实历史或真实协作 {fail.get('checks')}")
        print(code, "reference, publication, samples and evidence passed", flush=True)


def verify(client, platform, browser, preview=None, extensions_only=False):
    def call(method, path, headers=None, *, reject=False, **kwargs):
        response = client.request(method, path, headers=headers, **kwargs)
        body = response.json()
        if reject:
            require(response.status_code in {400, 403, 404, 409} or body.get("status") == "error",
                    f"请求应被拒绝 {method} {path}")
            return
        require(response.status_code == 200, f"{method} {path} HTTP {response.status_code}")
        if "code" not in body:
            return body
        require(body.get("code") == 200, f"{method} {path} {body.get('error')}")
        return body["data"]

    teacher = platform.teacher_headers
    teacher_id = call("POST", "/users/login", json=platform.teacher_credentials)["userId"]
    student_id, student = register_student(call)
    _, other = register_student(call)
    manage = "/task/manage/practice"
    base = "/lab/practice"
    call("GET", manage + "/templates", student, reject=True)
    examples = call("GET", manage + "/templates", teacher)
    require(len(examples) == 8 and sum(x["total"] for x in examples) == 47, "题目模板不完整")
    models = call("GET", "/models/catalog/llm", teacher)["models"]
    model = next(m for m in models if m["model"] == "ecnu-plus")
    if extensions_only:
        return verify_extensions(call, teacher, teacher_id, student, model)
    ids = {}
    data = {}
    for item in examples:
        code = item["code"]
        params = {"source": code, "model": model["model"], "provider": model["provider"]}
        task = call("POST", manage, teacher, json=params)
        ids[code] = task
        editor = "/task/manage/" + task
        rules = call("GET", editor + "/generic-grading", teacher)
        call("GET", editor + "/generic-grading", student, reject=True)
        detail = call("GET", editor, teacher)
        call("POST", editor + "/publish", teacher, reject=True)
        check_url = editor + "/generic-grading/verification"
        call("GET", check_url, student, reject=True)
        initial = call("GET", check_url, teacher)
        require(initial["draft"] and all(t["status"] == "UNTESTED" for t in initial["draft"]), "凭据不应跨题继承")
        for case in rules["cases"]:
            trial = call("POST", "/lab/generic-grading/" + task + "/preview", teacher, json={
                "testCase": case, "practice": rules["practice"], "datasetId": rules.get("datasetId"),
                "judgeModelId": rules.get("judgeModelId")})
            require(trial.get("status") == "PASSED", f"{code} 参考试评未通过 {case['name']} {trial.get('checks')}")
        call("POST", editor + "/publish", teacher)
        verified = call("GET", check_url, teacher)
        require(verified["sameChecks"] and len(verified["published"]) == item["total"]
                and all(t["status"] == "PASSED" and t["checkedAt"] for t in verified["draft"]), "发布凭据未匹配")
        paper = call("GET", "/task/" + task, student)
        require(not paper.get("referenceGraph") and paper["practice"]["totalCases"] == item["total"], "学生题面投影异常")
        for test in rules["cases"]:
            if test.get("sample") is None:
                require(test["inputs"]["question"] not in str(paper), "学生题面泄露隐藏输入")
        data[code] = (rules, detail["referenceGraph"], paper)
        print(code, "published", flush=True)
    require(len(call("GET", manage, teacher)) == 8, "教师题库列表不完整")
    visible = call("GET", "/task/list", student)
    require(set(ids).issubset({r.get("practiceCode") for r in visible}), "学生题号丢失")
    if preview:
        # 在任何答题、复制或下架操作前打开。体验账号从零分开始，教师也不会看到验收脚本的提交。
        open_browser(platform, ids, teacher_id, student_id, student, preview)
        return
    verify_public_lab(call, student_id, student, teacher, other, ids["A1007"], data["A1007"][2])
    # 检查完整任务列表，避免遗漏已写入任务表但还没有判题配置的残缺草稿。
    generate = manage + "/generate"
    before = {task["id"] for task in call("GET", "/task/manage/list", teacher)}
    denied = client.post(generate, headers=student, json={"requirement": "出一道图书馆咨询分流题。"})
    require(denied.status_code == 403, "学生调用 AI 出题接口未被禁止")
    invalid = client.post(generate, headers=teacher, json={"requirement": "图书馆咨询分流题只生成公开样例。"}).json()
    require(invalid.get("code") == 502 and "未通过校验" in invalid.get("message", ""),
            "没有隐藏用例的生成方案应因校验失败被拒绝")
    unsupported = client.post(generate, headers=teacher, json={"requirement": "出一道必须调用外部脚本的题。"}).json()
    require((unsupported.get("error") or {}).get("code") == "task_ai_unsupported", "未正确识别超出能力的出题需求")
    require({task["id"] for task in call("GET", "/task/manage/list", teacher)} == before, "AI 出题失败后遗留草稿")
    copy_path = manage + "/" + ids["A1005"] + "/copy"
    call("POST", copy_path, student, reject=True, json={"code": "COPY"})
    call("POST", copy_path, teacher, reject=True, json={"code": "a1005"})
    copy = call("POST", copy_path, teacher, json={"code": "B1005"})
    copied = call("GET", "/task/manage/" + copy, teacher)
    require(copy != ids["A1005"] and copied["publishStatus"] == "DRAFT" and not copied.get("publishedVersionId")
            and copied["referenceGraph"] == data["A1005"][1], "题目副本未独立保存")
    require(call("GET", "/task/manage/" + copy + "/generic-grading", teacher)["cases"] == data["A1005"][0]["cases"],
            "复制题目丢失用例")
    call("DELETE", "/task/manage/" + copy, teacher)
    duplicate = call("POST", manage, teacher, json={"source": "blank", "code": "a1004"})
    call("POST", "/task/manage/" + duplicate + "/publish", teacher, reject=True)
    call("DELETE", "/task/manage/" + duplicate, teacher)
    first = None
    for code, task in ids.items():
        rules, reference, paper = data[code]
        version = paper["publishedVersionId"]
        graph = {"graph": {**reference["graph"], "flowVersion": "training.flow/1"}}
        answer = {"versionId": version, "graph": graph, "source": "starter"}
        samples = paper["practice"]["samples"]
        url = base + "/" + task
        first_hidden = next(i for i, c in enumerate(rules["cases"]) if c.get("sample") is None)
        call("POST", url + "/samples/" + str(first_hidden), student, reject=True, json=answer)
        for sample in samples:
            preview = call("POST", url + "/samples/" + str(sample["index"]), student, json=answer)
            require(preview["status"] == "PASSED", f"{code} 公开试评失败 {preview.get('checks')}")
        args = {"userId": student_id, "taskId": task, "requestId": str(uuid4()),
                "inputs": samples[0]["inputs"], "graph": graph}
        run_id, _ = run(client, student, args)
        answer["runId"] = run_id
        call("POST", url + "/submit", other, reject=True, json=answer)
        call("POST", url + "/submit", student, reject=True, json={**answer, "versionId": str(uuid4())})
        for _ in range(2):
            require(call("POST", url + "/submit", student, json=answer) == run_id, "重复交卷没有复用同一份记录")
        history = base + "/history/" + run_id
        call("GET", history, other, reject=True)
        call("GET", base + "/teacher/" + task, student, reject=True)
        call("GET", base + "/teacher/" + task + "/cases", student, reject=True)
        deadline = time.monotonic() + 120
        while True:
            report = call("GET", history, student)
            if report["attempt"]["status"] not in {"PENDING", "RUNNING"}:
                break
            require(time.monotonic() < deadline, f"{code} 评测超时")
            time.sleep(.4)
        if report["attempt"].get("score") != 100:
            detail = call("GET", "/lab/submissions/" + run_id + "/evaluation", teacher)
            failures = [(case["name"], case.get("reason"), [c["message"] for c in case.get("checks", [])
                         if c["status"] != "PASSED"]) for case in detail.get("cases", []) if case["status"] != "PASSED"]
            raise AssertionError(f"{code} 参考图未通过 {failures}")
        for case in report["cases"]:
            if not case.get("sample"):
                require(not case.get("output") and not case.get("checks") and not case.get("usage"), "报告泄露隐藏用例详情")
        attempts = call("GET", base + "/teacher/" + task, teacher, params={"page": 1, "pageSize": 100})
        require(attempts["total"] == 1 and attempts["items"][0]["score"] == 100, "重复计分")
        stats = call("GET", base + "/teacher/" + task + "/cases", teacher)
        require(len(stats) == len(rules["cases"]) and all(
            x["index"] == i and x["versionId"] == version and x["attempts"] == x["passed"] == 1
            and x["sample"] == (rules["cases"][i].get("sample") is not None)
            for i, x in enumerate(stats)), f"{code} 教师用例统计错误")
        print(code, len(report["cases"]), "cases passed", flush=True)
        if first is None:
            first = run_id
    scores = call("GET", base + "/standings", student)
    require(scores["items"][0]["mine"] and scores["items"][0]["points"] == 800, "排行榜未按当前版本计分")
    require(len(call("GET", base + "/progress", student)) == 8, "作答进度不完整")
    if browser:
        fresh_id, fresh = register_student(call)
        open_browser(platform, ids, teacher_id, fresh_id, fresh, None)
    verify_extensions(call, teacher, teacher_id, student, model)
    call("POST", "/task/manage/" + ids["A1001"] + "/unpublish", teacher)
    require(call("GET", base + "/standings", student)["items"][0]["points"] == 700, "下架后仍计分")
    require(call("GET", base + "/history/" + first, student)["attempt"]["score"] == 100, "下架后丢失历史成绩")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--extensions-only", action="store_true", help="只运行进阶题与共享知识库回归")
    mode.add_argument("--browser", action="store_true", help="运行接口与浏览器验收")
    mode.add_argument("--preview", dest="preview", action="store_const", const="interactive",
                      help="用临时数据库打开学生和教师两个 Chrome 窗口，全部关闭后清理")
    mode.add_argument("--check-preview", dest="preview", action="store_const", const="check",
                      help="以无头模式检查双窗口预览，完成后自动退出")
    parser.add_argument("--postgres-bin", help="本机 PostgreSQL 工具目录。缺省使用隔离容器。")
    parser.add_argument("--backend", type=Path, default=ROOT / "agent-training-backend",
                        help="待验收的编译副本，默认使用仓库内构建结果")
    args = parser.parse_args()
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    if args.preview:
        print("正在准备 8 道题和临时账号。模型响应由本机模拟，关闭两个窗口后会清除本次数据。", flush=True)
    with TemporaryDirectory(prefix="practice-jars-", dir=cache) as temp, fixture_model() as url:
        jars, _ = snapshot_packages(args.backend, Path(temp))
        with local_services(lesson_only=True) as (lesson, _), classroom_platform(
                jars, model_url=url, lesson_url=lesson, weather_url=url, postgres_bin=args.postgres_bin) as platform:
            with httpx.Client(base_url=platform.gateway_url + "/agent/api", timeout=100, trust_env=False) as client:
                verify(client, platform, args.browser, args.preview, args.extensions_only)
    print("预览已结束，临时实例已关闭。" if args.preview else "Agent OJ 验收通过，模型响应使用本机替身")


if __name__ == "__main__":
    main()
