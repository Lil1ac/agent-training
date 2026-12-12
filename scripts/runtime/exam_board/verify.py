"""通过真实 Task、Lab、Dify 执行一次考试交卷，再核对异常后自动计分、封榜与最终成绩。"""
import json
import os
import time
import uuid
from datetime import datetime, timedelta, timezone

import httpx
from psycopg.types.json import Jsonb
from bench import CASES, settle, user_headers
from environment import PORTS, connect, state, url, workdir
from verify_run_chain import graph


def call(client, method, url_, who, role="student", expected=200, **kwargs):
    r = client.request(method, url_, headers=user_headers(str(who), role), **kwargs)
    try:
        body = r.json()
    except ValueError:
        raise AssertionError((method, url_, r.status_code, r.text[:250]))
    assert body["code"] == expected, (method, url_, body)
    return body["data"]


def legacy_fixture(db, task, owner, students, start, end):
    """模拟已经持久化的旧考试，保留名单、时间和旧答卷的回归覆盖。"""
    exam = uuid.uuid4()
    with db.transaction():
        db.execute(
            "INSERT INTO task_exam(id,owner_id,title,starts_at,ends_at) VALUES(%s,%s,'历史试卷',%s,%s)",
            (exam, owner, start, end),
        )
        db.execute(
            """INSERT INTO task_exam_question(exam_id,task_id,version_id,title,ordinal,max_points)
                      SELECT %s,id,published_version_id,name,0,30 FROM task_repository WHERE id=%s""",
            (exam, task),
        )
        for seat, student in enumerate(students, 1):
            db.execute(
                "INSERT INTO task_exam_candidate(exam_id,student_id,seat) VALUES(%s,%s,%s)",
                (exam, student, seat),
            )
    return str(exam)


def run():
    os.environ["JWT_SECRET"] = state()["secret"]
    task_url = url(PORTS["task"]) + "/api/task"
    lab = url(PORTS["DATABASE"]) + "/api/lab"
    teacher, student1, student2, outsider, other_teacher, admin = [uuid.uuid4() for _ in range(6)]
    task = uuid.uuid4()
    g = graph()
    safe_name = "考试联调-" + task.hex[:8]
    protocol = {
        "mode": "STANDARD",
        "steps": [
            {
                "stepId": "wire",
                "index": 0,
                "title": "检查输出连接",
                "guide": "确认开始节点与结束节点已经相连",
                "validators": [
                    {
                        "type": "EDGE_EXISTS",
                        "sourceNodeId": "start",
                        "targetNodeId": "end",
                        "message": "请连接开始与结束节点",
                    }
                ],
            }
        ],
    }
    cases = [
        {
            "name": "用例" + str(i),
            "inputs": {"text": text},
            "checks": [
                {
                    "id": "equals",
                    "label": "返回内容",
                    "type": "EQUALS",
                    "output": "result",
                    "outputFormat": "TEXT",
                    "expected": expect,
                }
            ],
        }
        for i, (text, expect) in enumerate([("甲", "甲"), ("乙", "不同")], 1)
    ]
    grading = {"enabled": True, "cases": cases}
    now = datetime.now(timezone.utc)
    with connect() as db, httpx.Client(timeout=45, trust_env=False) as client:
        for i, role in [
            (teacher, "teacher"),
            (student1, "student"),
            (student2, "student"),
            (outsider, "student"),
            (other_teacher, "teacher"),
            (admin, "admin"),
        ]:
            db.execute(
                "INSERT INTO users(id,username,role) VALUES(%s,%s,%s)", (i, "考试" + i.hex[:7], role)
            )
        db.execute(
            """INSERT INTO task_repository(id,name,dify_app_mode,template_graph,dify_graph,standard_step_protocol,generic_grading,publish_status)
            VALUES(%s,%s,'workflow',%s,%s,%s,%s,'DRAFT')""",
            (task, safe_name, Jsonb({"graph": g}), Jsonb({"graph": g}), Jsonb(protocol), Jsonb(grading)),
        )
        publish = lambda: call(client, "POST", task_url + f"/manage/{task}/publish", teacher, "teacher")
        publish()
        original = db.execute(
            "SELECT published_version_id FROM task_repository WHERE id=%s", (task,)
        ).fetchone()[0]
        paper = {
            "title": "工作流公开测试 " + task.hex[:6],
            "questions": [{"taskId": str(task), "maxPoints": 30}],
        }
        exam = call(client, "POST", task_url + "/tests", teacher, "teacher", json=paper)
        candidate = lab + "/tests/" + exam
        # 保留一份真实旧结构的试卷，验证升级后既有名单与答卷不会进入公开目录。
        future = legacy_fixture(
            db, task, teacher, [student1], now + timedelta(hours=1), now + timedelta(hours=2)
        )
        future_base = lab + "/exams/" + future
        call(
            client,
            "POST",
            task_url + "/exams",
            teacher,
            "teacher",
            expected=410,
            json=dict(paper, students=[str(student1)]),
        )
        assert call(client, "GET", future_base, student1)["questions"] == []
        call(client, "GET", future_base + "/board", student1, expected=403)
        call(client, "GET", task_url + f"/tests/{future}/questions/{task}", outsider, expected=403)
        call(client, "POST", lab + "/tests/" + future + "/join", outsider, expected=403)
        call(
            client,
            "GET",
            future_base + f"/work/{task}/standard/workflow",
            student1,
            expected=410,
            params={"userId": str(student1), "taskId": str(task)},
        )
        for account, role in [
            (student1, "student"),
            (outsider, "student"),
            (other_teacher, "teacher"),
            (teacher, "teacher"),
            (admin, "admin"),
        ]:
            directory = call(client, "GET", task_url + "/tests", account, role)["items"]
            assert any(
                t["id"] == exam and t["maxPoints"] == 30 and t["questionCount"] == 1 for t in directory
            )
            assert all(t["id"] != future for t in directory)
        assert any(
            t["id"] == exam
            for t in call(client, "GET", task_url + "/tests/managed", teacher, "teacher")["items"]
        )
        assert not any(
            t["id"] == exam
            for t in call(client, "GET", task_url + "/tests/managed", other_teacher, "teacher")["items"]
        )
        call(client, "GET", task_url + "/tests/managed", student1, expected=403)
        info = call(client, "GET", candidate, student1)
        assert (
            info["publicTest"]
            and info.get("seat") is None
            and info.get("endsAt") is None
            and len(info["questions"]) == 1
        )
        assert call(client, "GET", candidate + "/board", outsider)["top"] == []
        call(
            client,
            "GET",
            candidate + f"/work/{task}/standard/workflow",
            student1,
            expected=403,
            params={"taskId": str(task)},
        )
        assert (
            db.execute("SELECT count(*) FROM lab_exam_candidate WHERE exam_id=%s", (exam,)).fetchone()[0]
            == 0
        )
        # 模拟发布时间快于应用时钟。公开测试按发布状态开放，发布时间只参与目录排序。
        for relation in ("task_exam","lab_exam"):
            db.execute(f"UPDATE {relation} SET starts_at=now()+interval '10 minutes' WHERE id=%s AND public_test", (exam,))
        assert call(client, "GET", candidate, student1)["questions"]
        seat = call(client, "POST", candidate + "/join", student1)
        assert call(client, "POST", candidate + "/join", student1) == seat
        other_seat = call(client, "POST", candidate + "/join", other_teacher, "teacher")
        admin_seat = call(client, "POST", candidate + "/join", admin, "admin")
        owner_seat = call(client, "POST", candidate + "/join", teacher, "teacher")
        assert len({seat, other_seat, admin_seat, owner_seat}) == 4
        call(client, "GET", candidate + "/submissions", other_teacher, "teacher", expected=403)
        call(client, "POST", candidate + "/finalize", teacher, "teacher", expected=409)
        db.execute("UPDATE task_repository SET name=name||'（新版）' WHERE id=%s", (task,))
        publish()
        current = db.execute(
            "SELECT published_version_id FROM task_repository WHERE id=%s", (task,)
        ).fetchone()[0]
        assert current != original
        frozen = call(client, "GET", task_url + f"/tests/{exam}/questions/{task}", student1)
        assert frozen["publishedVersionId"] == str(original) and frozen["name"] == safe_name
        assert "cases" not in json.dumps(frozen.get("genericGrading", {}))
        scope = candidate + "/work/" + str(task) + "/standard"
        params = {"taskId": str(task), "userId": str(student1)}
        call(client, "GET", lab + "/standard/workflow", student1, params=params)
        call(client, "GET", scope + "/workflow", student1, params=params)
        action = dict(params, graphData=g)
        call(client, "POST", scope + "/workflow", student1, json=action)
        call(client, "POST", scope + "/step/validate", student1, json=action)
        call(client, "POST", scope + "/step/complete", student1, json=action)
        assert {
            r[0]
            for r in db.execute(
                "SELECT task_version_id FROM student_workflow WHERE user_id=%s AND task_id=%s",
                (student1, task),
            )
        } == {original, current}
        body = dict(params, requestId=str(uuid.uuid4()), graph=g, inputs={"text": "考试运行"})
        events = []
        with client.stream(
            "POST", scope + "/execute/stream", headers=user_headers(str(student1)), json=body
        ) as stream:
            for line in stream.iter_lines():
                if line.startswith("data:"):
                    try:
                        events.append(json.loads(line[5:]))
                    except ValueError:
                        pass
        found = db.execute(
            "SELECT id,status FROM lab_workflow_run WHERE request_id=%s AND exam_id=%s",
            (body["requestId"], exam),
        ).fetchone()
        assert found and found[1] == "SUCCEEDED", (found, events[-2:])
        call(client, "POST", scope + "/submit", student1, params={"taskId": str(task)}, json=g)
        call(client, "POST", scope + "/submit", student1, params={"taskId": str(task)}, json=g)
        call(client, "POST", scope + "/reset", student1, params=params, expected=409)
        for relation in ("task_exam","lab_exam"):
            db.execute(f"UPDATE {relation} SET starts_at=now() WHERE id=%s AND public_test", (exam,))
        run = found[0]
        for _ in range(150):
            v = db.execute(
                "SELECT e.status,a.points FROM lab_workflow_evaluation e JOIN lab_exam_answer a USING(submitted_run_id) WHERE e.submitted_run_id=%s",
                (run,),
            ).fetchone()
            if v and v[1] is not None:
                break
            time.sleep(0.3)
        assert v == ("FAILED", 1500), v
        board = call(client, "GET", candidate + "/board", student1)
        assert board["mine"] == dict(seat=seat, score=1500, graded=1, rank=1)
        assert call(client, "GET", candidate + "/submissions", teacher, "teacher")["total"] == 1
        call(client, "GET", lab + f"/submissions/{run}/evaluation", other_teacher, "teacher", expected=403)
        # 用隔离库模拟一例异常、随后两例结论齐全的结果写回，验证封榜限制。
        legacy_exam = legacy_fixture(
            db, task, teacher, [student1, student2], now - timedelta(minutes=1), now + timedelta(hours=1)
        )
        base = lab + "/exams/" + legacy_exam
        call(client, "GET", base, student1)
        call(client, "POST", base + f"/work/{task}/standard/submit", student1, expected=410,
             params={"taskId": str(task)}, json=g)
        progress, r2 = uuid.uuid4(), uuid.uuid4()
        with db.transaction():
            db.execute(
                "INSERT INTO student_workflow(id,user_id,task_id,task_version_id,exam_id) VALUES(%s,%s,%s,%s,%s)",
                (progress, student2, task, current, legacy_exam),
            )
            db.execute(
                """INSERT INTO lab_workflow_run(id,progress_id,user_id,task_id,task_version_id,mode,request_id,request_hash,graph_revision,graph_data,status,reconcile_at)
                VALUES(%s,%s,%s,%s,%s,'standard',%s,'check',0,'{}','SUCCEEDED',now())""",
                (r2, progress, student2, task, current, r2),
            )
            db.execute("INSERT INTO lab_workflow_submission(submitted_run_id) VALUES(%s)", (r2,))
            db.execute(
                """INSERT INTO lab_workflow_evaluation(submitted_run_id,evaluation_type,status,total_cases,case_results)
                VALUES(%s,'GENERIC','FAILED',2,%s)""",
                (r2, Jsonb([dict(CASES[0], status="ERROR"), CASES[1]])),
            )
            assert (
                db.execute(
                    "SELECT status FROM lab_workflow_evaluation WHERE submitted_run_id=%s", (r2,)
                ).fetchone()[0]
                == "ERROR"
            )
            db.execute(
                "UPDATE lab_exam SET freeze_at=now()-interval '2 minutes',ends_at=now()-interval '1 minute' WHERE id=%s",
                (legacy_exam,),
            )
        call(client, "POST", base + "/finalize", teacher, "teacher", expected=409)
        assert settle(db, r2)
        assert not settle(db, r2)
        call(
            client,
            "POST",
            base + f"/work/{task}/standard/submit",
            student2,
            expected=410,
            params={"taskId": str(task)},
            json=g,
        )
        hidden = call(client, "GET", base + "/board", student2)
        assert hidden["frozen"] and not hidden["top"] and not hidden.get("mine")
        assert call(client, "GET", base + "/board", teacher, "teacher")["top"][0]["score"] == 1500
        call(client, "POST", base + "/finalize", teacher, "teacher")
        final = call(client, "GET", base + "/board", student2)
        assert final["finalized"] and not final["frozen"] and final["mine"]["score"] == 1500
        assert (
            db.execute("SELECT board_version FROM lab_exam WHERE id=%s", (legacy_exam,)).fetchone()[0]
            == 1
        )
        # 清单尚未生成的故障答卷可由负责教师重新排队，随后使用冻结图跑完真实隐藏用例。
        retry_exam = call(
            client, "POST", task_url + "/tests", teacher, "teacher", json=dict(paper, title="公开测试判题恢复")
        )
        retry_base = lab + "/tests/" + retry_exam
        call(client, "POST", retry_base + "/join", student1)
        progress3, run3 = uuid.uuid4(), uuid.uuid4()
        with db.transaction():
            db.execute(
                "INSERT INTO student_workflow(id,user_id,task_id,task_version_id,exam_id) VALUES(%s,%s,%s,%s,%s)",
                (progress3, student1, task, current, retry_exam),
            )
            db.execute(
                """INSERT INTO lab_workflow_run(id,progress_id,user_id,task_id,task_version_id,mode,request_id,request_hash,graph_revision,graph_data,status,reconcile_at)
                SELECT %s,%s,user_id,task_id,%s,mode,%s,request_hash,graph_revision,graph_data,'SUCCEEDED',now() FROM lab_workflow_run WHERE id=%s""",
                (run3, progress3, current, uuid.uuid4(), run),
            )
            db.execute("INSERT INTO lab_workflow_submission(submitted_run_id) VALUES(%s)", (run3,))
            db.execute(
                "INSERT INTO lab_workflow_evaluation(submitted_run_id,evaluation_type,status) VALUES(%s,'GENERIC','ERROR')",
                (run3,),
            )
        retry = retry_base + f"/submissions/{run3}/retry"
        assert call(client, "GET", retry_base + "/submissions", teacher, "teacher")["items"][0][
            "retryable"
        ]
        call(client, "POST", retry, other_teacher, "teacher", expected=403)
        call(client, "POST", retry, teacher, "teacher")
        call(client, "POST", retry, teacher, "teacher", expected=409)
        for _ in range(150):
            restored = call(client, "GET", retry_base + "/board", student1).get("mine")
            if restored:
                break
            time.sleep(0.3)
        assert restored and restored["score"] == 1500, restored
        ids = dict(
            teacher=str(teacher),
            student=str(student1),
            fresh=str(student2),
            task=str(task),
            exam=exam,
            title=paper["title"],
            version=str(original),
            run=str(run),
            legacyExam=legacy_exam,
            legacyRun=str(r2),
        )
        (workdir() / "verified-fixture.json").write_text(
            json.dumps(ids, ensure_ascii=False), encoding="utf8"
        )
        print("通过公开目录、各角色自主参加、唯一编号、固定版本、Dify 运行与核分、异常后结算和历史名单隔离。")


if __name__ == "__main__":
    run()
