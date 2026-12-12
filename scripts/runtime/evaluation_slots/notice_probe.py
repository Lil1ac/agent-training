"""在隔离容器内用真实师生身份调用 Lab 和 User API。"""
import json
import sys
import time
from uuid import NAMESPACE_URL, uuid5

import bench
from verify_run_chain import user_headers

bench.LABS[1] = bench.LABS[0]
teacher = str(uuid5(NAMESPACE_URL, bench.TASK + "/reviewer"))
alice, bob = bench.STUDENTS
users = "http://users:8086/api/users/me/notifications"
lab = bench.LABS[0]


def call(method, url, who, role="student", **kwargs):
    response = bench.CLIENT.request(method, url, headers=user_headers(who, role), **kwargs)
    response.raise_for_status()
    body = response.json()
    return body["data"] if isinstance(body, dict) and "code" in body else body


def inbox(who):
    role = "teacher" if who == teacher else "student"
    return call("GET", users, who, role)["notices"]["items"]


def until(check):
    for _ in range(160):
        if check():
            return
        time.sleep(.25)
    raise AssertionError("等待通知或评测状态超时")


def check_auto():
    bench.prepare()
    bench.submit(0)
    bench.submit(0)
    until(lambda: len(inbox(alice)) == 2)
    items = inbox(alice)
    assert [i["kind"] for i in items] == ["RESULT_READY", "SUBMITTED"], items
    assert items[0]["status"] == "PASSED" and not items[0]["reviewed"]
    assert inbox(bob) == [] and inbox(teacher) == []
    print("自动判定及重复交卷通过", flush=True)


def submit_with_unavailable_judge():
    (bench.OUTPUT / "unavailable-judge").touch()
    bench.submit(1)
    with bench.db() as db, db.cursor() as cur:
        def finished():
            cur.execute("SELECT count(*) FROM lab_workflow_evaluation WHERE status='ERROR'")
            return cur.fetchone()[0] == 1
        until(finished)
    print("消息队列离线期间，已记录提交回执和评测异常", flush=True)


def check_error_delivery():
    until(lambda: len(inbox(bob)) == 2)
    assert inbox(teacher) == []
    result, receipt = inbox(bob)
    run = result["submittedRunId"]
    assert result["kind"] == "RESULT_READY" and not result["reviewed"] and result["status"] == "ERROR"
    assert receipt["submittedRunId"] == run and receipt["kind"] == "SUBMITTED"
    personal = lab + "/me/submissions/" + run + "/evaluation"
    summary = call("GET", personal, bob)
    assert summary["status"] == "ERROR" and "cases" not in summary and "judgeModelId" not in summary
    denied = bench.CLIENT.get(personal, headers=user_headers(alice))
    assert denied.status_code == 404 or denied.json().get("code") == 404
    call("POST", users + "/" + result["noticeId"] + "/read", bob)
    # 重投相同事件并检查已读状态，模拟发布确认后生产者宕机。
    with bench.db() as db, db.cursor() as cur:
        cur.execute("""INSERT INTO lab_submission_notice_outbox(event_id,submitted_run_id,task_id,recipient_id,
                       kind,verdict,reviewed) VALUES(%s,%s,%s,%s,'RESULT_READY','ERROR',false)""",
                    (result["noticeId"], run, bench.TASK, bob))
        db.commit()  # 先提交模拟补投，后台发布器才能领取。
        def drained():
            cur.execute("SELECT count(*) FROM lab_submission_notice_outbox")
            return cur.fetchone()[0] == 0
        until(drained)
    assert len(inbox(bob)) == 2 and inbox(bob)[0]["seen"]
    assert inbox(teacher) == [] and len(inbox(alice)) == 2
    (bench.OUTPUT / "notice-actors.json").write_text(json.dumps(dict(bob=bob, teacher=teacher)))
    print("异常评测通知、越权读取拦截及重投去重通过", flush=True)


if __name__ == "__main__":
    {"auto": check_auto, "submit-error": submit_with_unavailable_judge, "delivery": check_error_delivery}[sys.argv[1]]()
