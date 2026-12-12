"""在独立 Compose 内通过两台 Lab 提交同一批成功运行，并发发送固定节奏的学生试跑。"""
import json
import math
import os
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from uuid import NAMESPACE_URL, uuid4, uuid5

import httpx
import psycopg2

from fixture import OUTPUT, TASK, graph, lab_probe

GRAPH = graph(None)
ANSWERS = int(os.environ.get("EVAL_BENCH_ANSWERS", "8"))
STUDENTS = [str(uuid5(NAMESPACE_URL, TASK + str(i))) for i in range(ANSWERS)]
CLIENT = httpx.Client(timeout=60, trust_env=False)
LABS = ["http://lab-a:8084/api/lab", "http://lab-b:8084/api/lab"]


def db():
    connection = psycopg2.connect(host="postgres", dbname="postgres", user="postgres", password=os.environ["JWT_SECRET"])
    connection.autocommit = True
    return connection


def api(i, path, user, method="POST", **kwargs):
    res = CLIENT.request(method, LABS[i % 2] + path, headers=lab_probe.user_headers(user), **kwargs)
    data = res.json()
    assert res.is_success and data["code"] == 200, (path, res.status_code, data)
    return data.get("data")


def run_body(user, probe):
    return dict(userId=user, taskId=TASK, graph=GRAPH, inputs={"probe_id": probe}, requestId=str(uuid4()))


def install_events():
    conn = db()
    with conn.cursor() as cur:
        # 两个版本在同样的边缘事件打点。按提交和令牌重建并行度，以免采样错过短用例。
        cur.execute("""
            CREATE TABLE eval_bench_events(at timestamptz, token uuid, entering boolean, worker inet,
                                           started boolean, answer uuid);
            CREATE FUNCTION eval_bench_event() RETURNS trigger LANGUAGE plpgsql AS $$
            BEGIN
                IF NEW.status='RUNNING' AND OLD.status='PENDING' AND NEW.claim_token IS NOT NULL THEN
                    INSERT INTO eval_bench_events VALUES(clock_timestamp(),NEW.claim_token,true,inet_client_addr(),false,NEW.submitted_run_id);
                ELSIF NEW.status='RUNNING' AND OLD.prepared_token IS NOT NULL AND NEW.prepared_token IS NULL THEN
                    INSERT INTO eval_bench_events VALUES(clock_timestamp(),NEW.claim_token,false,inet_client_addr(),true,NEW.submitted_run_id);
                ELSIF OLD.status='RUNNING' AND NEW.status<>'RUNNING' AND OLD.claim_token IS NOT NULL THEN
                    INSERT INTO eval_bench_events VALUES(clock_timestamp(),OLD.claim_token,false,inet_client_addr(),false,OLD.submitted_run_id);
                END IF;
                RETURN NULL;
            END $$;
            CREATE TRIGGER eval_event AFTER UPDATE ON lab_workflow_evaluation FOR EACH ROW EXECUTE FUNCTION eval_bench_event();
        """)
        cur.execute("SELECT to_regclass('lab_workflow_evaluation_case') IS NOT NULL")
        if cur.fetchone()[0]:
            cur.execute("CREATE TRIGGER eval_case_event AFTER UPDATE ON lab_workflow_evaluation_case "
                        "FOR EACH ROW EXECUTE FUNCTION eval_bench_event()")
    conn.close()


def prepare():
    install_events()
    runs = []
    for i, student in enumerate(STUDENTS):
        action = dict(userId=student, taskId=TASK)
        api(i, "/standard/workflow", student, "GET", params=action)
        api(i, "/standard/step/complete", student, json=dict(action, graphData=GRAPH))
        run = api(i, "/standard/execute", student, json=run_body(student, "prep"))
        runs.append(run["runId"])
    (OUTPUT / "runs.json").write_text(json.dumps(runs))


def trial(i, student=None):
    student = student or str(uuid5(NAMESPACE_URL, TASK + "trial" + str(i)))
    started = time.time()
    engine = terminal = None
    with CLIENT.stream("POST", LABS[i % 2] + "/experiment/execute/stream", headers=lab_probe.user_headers(student),
                       json=run_body(student, f"trial-{i}")) as res:
        for line in res.iter_lines():
            if not line.startswith("data:"):
                continue
            try:
                event = json.loads(line[5:])
            except ValueError:
                continue
            if event.get("event") == "workflow_started" and engine is None:
                engine = time.time()
            if event.get("event") == "workflow_finished":
                terminal = event.get("data", {}).get("status")
    return dict(at=started, start_ms=round((engine-started)*1000, 1) if engine else None,
                total_ms=round((time.time()-started)*1000, 1), success=terminal == "succeeded")


def submit(i):
    t0 = time.time()
    api(i, "/standard/submit", STUDENTS[i], params={"taskId": TASK}, json=GRAPH)
    return round((time.time()-t0)*1000, 1)


def reset(cur, runs, slots):
    # 仅此随机隔离项目重放夹具：恢复同一组冻结运行的交卷前状态，交卷仍经过真实 HTTP 事务。
    cur.execute("SELECT count(*) FROM student_workflow WHERE task_id=%s AND user_id::text=ANY(%s) "
                "AND last_run_id::text=ANY(%s)", (TASK, STUDENTS, runs))
    assert cur.fetchone()[0] == len(runs)
    cur.execute("DELETE FROM lab_workflow_evaluation WHERE submitted_run_id::text=ANY(%s)", (runs,))
    cur.execute("DELETE FROM lab_workflow_submission WHERE submitted_run_id::text=ANY(%s)", (runs,))
    cur.execute("UPDATE student_workflow SET status='IN_PROGRESS',submitted_run_id=NULL WHERE task_id=%s "
                "AND mode='standard' AND user_id::text=ANY(%s)", (TASK, STUDENTS))
    cur.execute("UPDATE lab_evaluation_budget SET max_active=%s WHERE id=1", (slots,))


def p95(values):
    return round(sorted(values)[math.ceil(.95*len(values))-1], 1) if values else None


def capacity():
    response = CLIENT.get("http://engine-a:5001/internal/agent-training/v1/engine/capacity",
                          headers={"Authorization": "Bearer " + os.environ["JWT_SECRET"]})
    response.raise_for_status()
    return response.json()


def same_student_trial(cur, runs):
    # 让原学员在一次隐藏模型调用已经开始后点试跑，区分同账号互斥和全局容量竞争。
    reset(cur, runs, 2)
    entered = OUTPUT / "entered-execute"
    entered.unlink(missing_ok=True)
    gate = OUTPUT / "hold-execute"
    gate.touch()
    try:
        submit(0)
        deadline = time.monotonic() + 15
        while not entered.exists():
            if time.monotonic() >= deadline:
                raise TimeoutError("隐藏用例没有进入模型")
            time.sleep(.025)
        with ThreadPoolExecutor(1) as pool:
            running = pool.submit(trial, 999, STUDENTS[0])
            # 保留至少一个调度轮询周期，让试跑与隐藏用例确定重叠。
            time.sleep(.7)
            gate.unlink(missing_ok=True)
            result = running.result()
    finally:
        gate.unlink(missing_ok=True)
    for _ in range(100):
        cur.execute("SELECT status FROM lab_workflow_evaluation WHERE submitted_run_id=%s", (runs[0],))
        status = cur.fetchone()[0]
        if status == "PASSED":
            return dict(trial=result, verdict=status)
        time.sleep(.1)
    raise AssertionError(("交卷学员试跑结束后评测未通过", status))


def simultaneous_answers(cur, runs):
    # 只在本轮专用数据库用与领取器相同的 advisory lock 暂缓派发，保证四张答卷先全部进入候选集。
    reset(cur, runs, 4)
    cur.execute("TRUNCATE eval_bench_events")
    gate = OUTPUT / "hold-execute"
    gate.touch()
    try:
        cur.execute("SELECT pg_advisory_lock(584243001)")
        try:
            with ThreadPoolExecutor(4) as pool:
                list(pool.map(submit, range(4)))
        finally:
            cur.execute("SELECT pg_advisory_unlock(584243001)")
        for _ in range(200):
            cur.execute("SELECT answer::text FROM eval_bench_events WHERE entering ORDER BY at LIMIT 4")
            first_four = [r[0] for r in cur.fetchall()]
            if len(first_four) == 4:
                break
            time.sleep(.05)
        assert sorted(first_four) == sorted(runs[:4]), ("其他答卷尚无占位时同卷已取得第二个位", first_four)
    finally:
        gate.unlink(missing_ok=True)
    for _ in range(200):
        cur.execute("SELECT count(*) FROM lab_workflow_evaluation WHERE status='PASSED' AND submitted_run_id::text=ANY(%s)",
                    (runs[:4],))
        if cur.fetchone()[0] == 4:
            return dict(slots=4, ready_answers=runs[:4], first_four_grants=first_four)
        time.sleep(.05)
    raise AssertionError("四份同时待判答卷未全部结束")


def measure(cur, runs, slots, profile, round_no):
    reset(cur, runs, slots)
    cur.execute("TRUNCATE eval_bench_events")
    cur.execute("SELECT to_regclass('lab_workflow_evaluation_case') IS NOT NULL")
    extra_active = "(SELECT count(*) FROM lab_workflow_evaluation_case WHERE status='RUNNING')" if cur.fetchone()[0] else "0"
    calls = OUTPUT / "model.jsonl"
    offset = calls.stat().st_size
    before = capacity()
    t0 = time.time()
    submits, trials = [], []
    peak = peak_wait = 0
    with ThreadPoolExecutor(max(24, len(runs) + 4)) as pool:
        for i in range(4 * len(runs)):
            time.sleep(max(0, t0 + i*.5 - time.time()))
            trials.append(pool.submit(trial, i))
            if slots and i == 0 and profile == "burst":
                submits.extend(pool.submit(submit, s) for s in range(len(runs)))
            if slots and profile == "steady" and i < len(runs)*2 and i % 2 == 0:
                submits.append(pool.submit(submit, i//2))
            if profile == "paired" and i % 8 == 0:
                # 每四秒同时提交两份冻结答卷，试跑仍按原有每秒两次的节奏到达。
                first = (i // 8) * 2
                submits.extend(pool.submit(submit, s) for s in range(first, min(first + 2, len(runs))))
            cur.execute(f"SELECT count(*) FILTER (WHERE status='RUNNING' AND claim_token IS NOT NULL)+{extra_active},"
                        "count(*) FILTER (WHERE status='PENDING') "
                        "FROM lab_workflow_evaluation")
            active, waiting = cur.fetchone()
            peak, peak_wait = max(active, peak), max(waiting, peak_wait)
            assert active <= slots
        responses = [f.result() for f in submits]
        interactive = [f.result() for f in trials]

    verdicts = []
    if slots:
        for _ in range(300):
            cur.execute("""SELECT extract(epoch FROM s.submitted_at)::float8,extract(epoch FROM e.first_started_at)::float8,
                       extract(epoch FROM e.auto_finished_at)::float8,e.status,e.case_results,e.capacity_refusals,
                       e.submitted_run_id::text
                       FROM lab_workflow_evaluation e JOIN lab_workflow_submission s USING(submitted_run_id)
                       WHERE s.submitted_run_id::text=ANY(%s)""", (runs,))
            verdicts = cur.fetchall()
            if len(verdicts) == len(runs) and all(row[2] for row in verdicts):
                break
            time.sleep(.2)
        assert len(verdicts) == len(runs) and all(r[3] == "PASSED" and
               [c["name"] for c in r[4]] == ["case-0", "case-1", "case-2"] for r in verdicts), [
                   (r[3], r[4][:1]) for r in verdicts]
    with calls.open("rb") as stream:
        stream.seek(offset)
        labels = [json.loads(line)["probe"] for line in stream]
    hidden = [label for label in labels if label.startswith("hidden-")]
    for i in range(3):
        assert hidden.count(f"hidden-{i}") == (len(runs) if slots else 0), hidden
    assert sum(t["success"] for t in interactive) == sum(s.startswith("trial-") for s in labels)
    end = max((r[2] for r in verdicts), default=time.time())
    start = min((r[0] for r in verdicts), default=t0)
    overlap = [t for t in interactive if start <= t["at"] <= end]
    for t in interactive:
        t["during_grading"] = bool(slots and start <= t["at"] <= end)
    after = capacity()
    assert before["pid"] == after["pid"] and after["limit"] == 6
    cur.execute("""SELECT max(active) FROM (SELECT sum(CASE WHEN entering THEN 1 ELSE -1 END)
                   OVER(ORDER BY at) active FROM eval_bench_events WHERE NOT started) s""")
    actual_peak = cur.fetchone()[0] or 0
    assert actual_peak <= slots
    cur.execute("""SELECT extract(epoch FROM e.at-s.at)::float8 * 1000 FROM eval_bench_events s
                   JOIN eval_bench_events e USING(token) WHERE s.started AND NOT e.entering AND NOT e.started""")
    durations = [round(r[0], 1) for r in cur.fetchall()]
    cur.execute("SELECT count(DISTINCT worker) FROM eval_bench_events WHERE entering")
    workers = cur.fetchone()[0]
    cur.execute("""SELECT answer::text, round(extract(epoch FROM at)*1000), entering FROM eval_bench_events
                   WHERE NOT started ORDER BY at""")
    events = [(a, int(ts), entering) for a, ts, entering in cur.fetchall()]
    in_flight = {}
    per_answer_peak = 0
    for answer, _, entering in events:
        in_flight[answer] = in_flight.get(answer, 0) + (1 if entering else -1)
        per_answer_peak = max(per_answer_peak, in_flight[answer])
    return dict(slots=slots, answers=len(runs), profile=profile, round=round_no,
                drain_s=round(end-start, 3) if slots else None,
                peak_per_answer=per_answer_peak, dispatch_events=events,
                peak_active=actual_peak, participating_workers=workers, case_ms=durations,
                engine_accepted=after["accepted"]-before["accepted"], engine_rejected=after["rejected"]-before["rejected"],
                wait_p95_ms=p95([(r[1]-r[0])*1000 for r in verdicts]),
                verdict_p95_ms=p95([(r[2]-r[0])*1000 for r in verdicts]), submit_ms=responses,
                answer_timings=[dict(answer=r[6], submitted=r[0], started=r[1], finished=r[2]) for r in verdicts],
                peak_active_sampled=peak, peak_pending_sampled=peak_wait, model_cases=len(hidden),
                capacity_refusals=sum(r[5] for r in verdicts), trials=interactive,
                overlap_start_p95_ms=p95([t["start_ms"] for t in overlap if t["success"]]),
                overlap_total_p95_ms=p95([t["total_ms"] for t in overlap if t["success"]]))


def main():
    if sys.argv[1] == "install":
        install_events()
        return
    if sys.argv[1] == "prepare":
        prepare()
        return
    runs = json.loads((OUTPUT / "runs.json").read_text())
    conn = db()
    with conn.cursor() as cur:
        if sys.argv[1] == "fault-submit":
            reset(cur, runs, 1)
            with ThreadPoolExecutor(2) as pool:
                list(pool.map(submit, [0, 0]))
            return
        for i in range(6):
            assert trial(i)["success"]
        results = []
        if sys.argv[1] in ("pair-waves", "pair-waves-reverse"):
            # 对照和两档混合负载共用同一引擎。可反序复核空载试跑本身的波动。
            order = (0, 4, 2) if sys.argv[1] == "pair-waves-reverse" else (2, 4, 0)
            for slots in order:
                if slots == 0:
                    control = measure(cur, runs, 0, "trial-only", 1)
                    (OUTPUT / "trial-control.json").write_text(json.dumps(control, indent=2))
                    continue
                row = measure(cur, runs, slots, "paired", 1)
                results.append(row)
                (OUTPUT / "measurements.json").write_text(json.dumps(results, indent=2))
                print(len(runs), slots, row["verdict_p95_ms"], flush=True)
            return
        if sys.argv[1] == "confirm-two":
            # 独立复核主要配置，两种构建均从相同快照冷启动并执行相同预热。
            row = measure(cur, runs, 2, "burst", 2)
            (OUTPUT / "measurements.json").write_text(json.dumps([row], indent=2))
            print(len(runs), 2, 2, row["drain_s"], flush=True)
            return
        if sys.argv[1] == "compare":
            # 先用一份答卷逆序重复，随后同一组32份交卷；两版本使用同一冻结 run ID 与同一到达节奏。
            schedule = [(1, 1, [1, 2, 4]), (1, 2, [4, 2, 1]), (len(runs), 1, [2, 0, 4, 1])]
            for count, number, order in schedule:
                for slots in order:
                    row = measure(cur, runs[:count], slots, "burst", number)
                    results.append(row)
                    (OUTPUT / "measurements.json").write_text(json.dumps(results, indent=2))
                    print(count, slots, number, row["drain_s"], flush=True)
            (OUTPUT / "same-student.json").write_text(json.dumps(same_student_trial(cur, runs), indent=2))
            (OUTPUT / "first-wave.json").write_text(json.dumps(simultaneous_answers(cur, runs), indent=2))
            return
        # 交换顺序削弱预热偏差；每个对照组使用相同的 32 次定速试跑。
        schedule = [(1,"burst",[0,1,2,4]), (2,"burst",[4,2,1,0]), (1,"steady",[2,4,1])]
        if ANSWERS == 32:
            schedule = [(1,"burst",[2,0,4,1])]
        for number, profile, order in schedule:
            for slots in order:
                row = measure(cur, runs, slots, profile, number)
                results.append(row)
                (OUTPUT / "measurements.json").write_text(json.dumps(results, indent=2))
                print(slots, profile, number, row["drain_s"], flush=True)
    conn.close()


if __name__ == "__main__":
    main()
