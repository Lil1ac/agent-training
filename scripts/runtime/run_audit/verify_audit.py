"""隔离 RabbitMQ 故障验收；按真实阻塞运行的 runId 对账，恢复操作始终只重放审计。"""
import hashlib
import json
import time
from contextlib import contextmanager
from uuid import UUID

import environment as env

compose, query, ready = env.compose, env.query, env.ready
OUT = env.OUT
QUEUE = "agent-training.run-audit.v1"


def driver(*args):
    compose("exec", "-T", "fixture", env.PY, "/bench/audit_driver.py", *args)


def run(label, count=1):
    driver("run", label, str(count))
    return json.loads((OUT / (label + ".json")).read_bytes())


def counts(run_id):
    run_id = str(UUID(run_id))
    saved = query(f"""SELECT count(*) FROM execution_trace WHERE id='{run_id}'""", "execution")
    snapshots = query(f"""SELECT count(*)||':'||count(DISTINCT(node_id,node_index)) FROM execution_snapshot
                           WHERE execution_trace_id='{run_id}'""", "execution")
    audit = json.loads(query(f"""SELECT json_build_object('status',status,'sends',audit_attempts,
            'confirmed',audit_published_at IS NOT NULL,'delivered',audit_delivered_at IS NOT NULL,
            'has_payload',audit_payload IS NOT NULL,'dispatches',dispatch_attempts) FROM lab_workflow_run WHERE id='{run_id}'"""))
    return dict(id=run_id, traces=int(saved), snapshots=int(snapshots.split(':')[0]),
                distinct_nodes=int(snapshots.split(':')[1]), **audit)


def complete(run_id):
    ready(lambda: query(f"SELECT audit_delivered_at IS NOT NULL FROM lab_workflow_run WHERE id='{UUID(run_id)}'") == "t",
          "Execution 落库回执")
    row = counts(run_id)
    assert row["traces"] == row["dispatches"] == 1
    assert row["snapshots"] == row["distinct_nodes"] == 3 and not row["has_payload"] and row["status"] == "SUCCEEDED", row
    return row


def setup():
    compose("up", "-d", "--pull", "never", "postgres", "redis", "fixture", "broker", "receipt-proxy")
    # 初始化脚本的临时进程已能经 Unix socket 查表。等正式服务监听 TCP，再创建审计库。
    ready(lambda: compose("exec", "-T", "postgres", "pg_isready", "-h", "127.0.0.1", "-U", "postgres")
          and query("SELECT to_regclass('lab_workflow_run')") == "lab_workflow_run", "Lab 数据库")
    query("CREATE DATABASE execution")
    resources = env.ROOT / "agent-training-backend/agent-training-service"
    query((resources / "service-execution/src/main/resources/schema.sql").read_text(encoding="utf-8-sig"), "execution")
    # 同一库重复应用审计迁移，验证幂等性。
    migration = (resources / "service-lab/src/main/resources/db/migration/V20261124_run_audit_published.sql").read_text()
    query(migration + "\n" + migration)
    compose("up", "-d", "--pull", "never", "lab-a", "execution")
    ready(lambda: "Started LabApplication" in compose("logs", "--tail=100", "lab-a"), "Lab")
    ready(lambda: "Started ExecutionApplication" in compose("logs", "--tail=100", "execution"), "Execution")


@contextmanager
def blocked_publisher():
    """连接仍可用时令本轮 Broker 暂停接收发布，保留 Lab 的 3 秒确认时限。"""
    watermark = ("exec", "-T", "broker", "rabbitmqctl", "set_vm_memory_high_watermark")
    compose(*watermark, "absolute", "1")
    try:
        yield
    finally:
        compose(*watermark, "0.6")


def verify():
    report = {}
    normal = run("normal")[0]
    report["normal"] = complete(normal["id"])
    print("正常消息已落库", flush=True)

    # 首次交卷会产生通知。此场景没有 User 消费者，通知补投会共用发布连接，
    # 可能先于审计触发阻塞。先隔离验证确认超时，并按本次 runId 查证。
    assert query("SELECT count(*) FROM lab_submission_notice_outbox") == "0"
    with blocked_publisher():
        timed = run("confirm-timeout")[0]["id"]
        ready(lambda: any(timed in line and "TimeoutException" in line
                          for line in compose("logs", "lab-a").splitlines()), "发布确认超时")
        before = counts(timed)
        assert before["has_payload"] and not before["confirmed"] and not before["delivered"], before
    report["confirm_timeout"] = dict(before=before, after=complete(timed))
    print("发布确认超时与恢复已验证", flush=True)

    (OUT / "hold").touch()
    crash = run("crash")[0]
    rid = crash["id"]
    ready(lambda: (OUT / "held").exists() and (OUT / "held").read_text() == rid, "已提交事务，回执暂停")
    before = counts(rid)
    assert not crash["delivered"] and before["traces"] == 1 and before["has_payload"] and not before["delivered"]
    driver("detail", rid, "teacher-pending.json")
    assert not json.loads((OUT / "teacher-pending.json").read_bytes())["auditDelivered"]
    compose("kill", "-s", "SIGKILL", "execution")
    (OUT / "hold").unlink()
    compose("start", "execution")
    after = complete(rid)
    driver("detail", rid, "teacher-ready.json")
    assert json.loads((OUT / "teacher-ready.json").read_bytes())["auditDelivered"]
    deliveries = [s.split("收到运行审计")[-1].strip() for s in compose("logs", "execution").splitlines()
                  if "收到运行审计" in s and rid in s]
    assert any("redelivered=true" in s for s in deliveries)
    report["crash"] = dict(before=before, after=after, deliveries=deliveries)
    print("消费者退出重投已验证", flush=True)

    compose("stop", "execution")
    # 反过来让交卷通知先遭遇阻塞。此处等待真实的通知重试，不更改投递时间或删除通知。
    # 同一连接上的新审计可能在发出前等待，不能要求每条消息都进入 confirm 计时。
    event = str(UUID(query(f"""SELECT event_id FROM lab_submission_notice_outbox
                               WHERE submitted_run_id='{UUID(rid)}' AND kind='SUBMITTED'""")))
    with blocked_publisher():
        ready(lambda: any(event in line and "TimeoutException" in line
                          for line in compose("logs", "lab-a").splitlines()), "交卷通知发布先受阻")
        batch = run("backlog", 6)
        assert all(not row["delivered"] for row in batch)
        ready(lambda: query("""SELECT count(*)>0 FROM lab_workflow_run
                              WHERE audit_payload IS NOT NULL AND audit_attempts>0""") == "t", "审计已领取")
        pending = query("""SELECT count(*) FROM lab_workflow_run
                           WHERE status='SUCCEEDED' AND dispatch_attempts=1 AND audit_payload IS NOT NULL
                             AND audit_published_at IS NULL AND audit_delivered_at IS NULL""")
        assert pending == "6", pending
    print("通知先阻塞时六条运行结果与待投审计已保留", flush=True)
    ready(lambda: query("SELECT count(*) FROM lab_workflow_run WHERE audit_payload IS NOT NULL AND audit_published_at IS NOT NULL") == "6",
          "积压已全部进入 Broker")
    started = time.monotonic()
    compose("start", "execution")
    ready(lambda: query("SELECT count(*) FROM lab_workflow_run WHERE audit_payload IS NOT NULL") == "0", "积压追平")
    elapsed = round(time.monotonic() - started, 3)
    report["backlog"] = dict(count=6, pending_during_notice_block=int(pending),
                             recovery_seconds_including_startup=elapsed, rows=[complete(r["id"]) for r in batch])
    print("积压已追平", flush=True)

    (OUT / "reject-read").touch()
    dead = run("dead")[0]["id"]
    ready(lambda: QUEUE + ".dead\t1" in compose("exec", "-T", "broker", "rabbitmqctl", "-q", "list_queues",
                                                 "name", "messages_ready"), "消费重试耗尽并进入死信队列")
    parked = counts(dead)
    assert parked["has_payload"] and parked["traces"] == 0
    (OUT / "reject-read").unlink()
    driver("replay", dead)
    report["dead_letter"] = dict(before=parked, after=complete(dead))

    # 落库回执可以早于消费确认。等 Broker 排空消息并观察到消费者退出，再删除本轮队列。
    ready(lambda: QUEUE + "\t0" in compose("exec", "-T", "broker", "rabbitmqctl", "-q", "list_queues",
                                           "name", "messages").splitlines(), "业务队列消费完成")
    compose("stop", "execution")
    ready(lambda: QUEUE + "\t0\t0" in compose("exec", "-T", "broker", "rabbitmqctl", "-q", "list_queues",
                                              "name", "messages", "consumers").splitlines(), "空队列的消费者已退出")
    compose("exec", "-T", "broker", "rabbitmqctl", "delete_queue", QUEUE)
    unrouted = run("unroutable")[0]["id"]
    ready(lambda: counts(unrouted)["sends"] >= 2, "不可路由退回重试")
    before = counts(unrouted)
    assert before["has_payload"] and not before["confirmed"]
    compose("start", "execution")
    report["unroutable"] = dict(before=before, after=complete(unrouted))

    compose("stop", "broker")
    offline = run("offline")[0]["id"]
    ready(lambda: counts(offline)["sends"] >= 1, "Broker 离线重试")
    before = counts(offline)
    assert before["has_payload"] and not before["delivered"]
    compose("start", "broker")
    report["broker_offline"] = dict(before=before, after=complete(offline))

    compose("stop", "execution")
    switch = run("switch")[0]["id"]
    ready(lambda: counts(switch)["confirmed"], "切换前核对在途")
    before = counts(switch)
    env.ENV["PROBE_TRANSPORT"] = "feign"
    compose("up", "-d", "execution", "lab-a")
    ready(lambda: "Started LabApplication" in compose("logs", "lab-a"), "Feign Lab")
    ready(lambda: "Started ExecutionApplication" in compose("logs", "execution"), "Feign Execution")
    driver("replay", switch)
    feign = complete(switch)
    env.ENV["PROBE_TRANSPORT"] = "rabbitmq"
    compose("up", "-d", "execution", "lab-a")
    ready(lambda: any(switch in s and "收到运行审计" in s for s in compose("logs", "execution").splitlines()),
          "切回 Rabbit 后消费旧通知")
    ready(lambda: QUEUE + "\t0\t0" in compose("exec", "-T", "broker", "rabbitmqctl", "-q", "list_queues",
                                                "name", "messages_ready", "messages_unacknowledged").splitlines(),
          "切换完成")
    report["switch_to_feign_and_back"] = dict(before=before, feign=feign, drained=complete(switch))
    calls = [json.loads(line)["probe"] for line in (OUT / "calls.jsonl").read_text().splitlines()]
    assert len(calls) == len(set(calls)) == 13
    run_ids = set(query("SELECT id FROM lab_workflow_run").splitlines())
    trace_ids = query("SELECT id FROM execution_trace", "execution").splitlines()
    report["total"] = dict(runs=len(run_ids), model_calls=len(calls), traces=len(trace_ids),
                           snapshots=int(query("SELECT count(*) FROM execution_snapshot", "execution")),
                           missing=len(run_ids - set(trace_ids)), duplicate_traces=len(trace_ids) - len(set(trace_ids)),
                           duplicate_model_calls=len(calls) - len(set(calls)))
    assert set(trace_ids) == run_ids
    assert report["total"]["traces"] == 13 and report["total"]["snapshots"] == 39
    for service in ("lab", "execution"):
        jar = env.ROOT / f"agent-training-backend/agent-training-service/service-{service}/target/service-{service}-0.0.1-SNAPSHOT.jar"
        report[service + "_sha256"] = hashlib.sha256(jar.read_bytes()).hexdigest()
    (OUT / "audit-result.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")


if __name__ == "__main__":
    OUT.mkdir(parents=True)
    print(OUT, flush=True)
    try:
        setup()
        verify()
    finally:
        logs = compose("logs", "--no-color", check=False).replace(env.ENV["PROBE_SECRET"], "[secret]")
        (OUT / "services.log").write_text(logs, encoding="utf-8")
        compose("down", "--volumes", "--remove-orphans")
