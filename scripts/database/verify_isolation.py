"""在一次性的 PostgreSQL 15 中验证服务权限；只删除本次创建的容器。

需要 Docker、本机 JDK/Maven。所有测试凭据只存内存，不连接日常数据库。
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET

from service_roles import OWNERSHIP, build_sql

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / ".cache/database-isolation"


def run(args: list[str], data: str | None = None, env: dict | None = None) -> subprocess.CompletedProcess:
    return subprocess.run(args, input=data, text=True, encoding="utf-8", errors="replace",
                          capture_output=True, env=env)


def denied(statement: str) -> str:
    # 在真正的受限登录连接中断言 SQLSTATE 42501；其他错误不能冒充权限拒绝。
    literal = statement.replace("'", "''")
    return f"""DO $probe$ BEGIN
        BEGIN EXECUTE '{literal}'; RAISE EXCEPTION 'unexpected permission';
        EXCEPTION WHEN insufficient_privilege THEN NULL; END;
    END $probe$;
    """


def verify(report_file: Path, backend: Path = ROOT / "agent-training-backend") -> None:
    CACHE.mkdir(parents=True, exist_ok=True)
    name = "agent-db-isolation-" + uuid.uuid4().hex[:8]
    password = secrets.token_hex(24)
    credentials = {role: secrets.token_hex(24) for role in OWNERSHIP}
    report = {"started_at": dt.datetime.now().astimezone().isoformat(), "postgres": 15,
              "checks": [], "schema_sha256": {}, "daily_environment_changed": False}
    created = False

    def sql(statement: str, role: str | None = None, *, expect_error: str | None = None) -> str:
        prefix = ""
        if role:
            # psql 在客户端读环境密码后新建 TCP 连接，实际验证 SCRAM 登录；不使用 SET ROLE 伪装。
            prefix = (f"\\setenv PGPASSWORD {credentials[role]}\n"
                      f"\\connect -reuse-previous=off 'host=127.0.0.1 dbname=verification user={role}'\n")
        result = run(["docker", "exec", "-i", name, "psql", "-X", "-q", "-At", "-U", "postgres",
                      "-d", "verification", "-v", "ON_ERROR_STOP=1"], prefix + statement)
        if expect_error:
            if result.returncode == 0 or expect_error not in result.stderr:
                raise AssertionError("Expected database rejection: " + expect_error)
        elif result.returncode:
            # 所有 SQL 和凭据仅用于临时库；输出仍只保留错误摘要，不打印原始输入。
            lines = [line for line in result.stderr.splitlines() if "ERROR:" in line]
            raise AssertionError("Database verification failed: " + " ".join(lines))
        return result.stdout.strip()

    def passed(check: str) -> None:
        report["checks"].append(check)
        print("PASS " + check, flush=True)

    try:
        # --env 仅给出变量名，密码不出现在命令行参数中。
        env = {**os.environ, "POSTGRES_PASSWORD": password}
        started = run(["docker", "run", "-d", "--name", name, "--label", "agent-training.test=database-isolation",
                       "-e", "POSTGRES_PASSWORD", "-e", "POSTGRES_DB=verification",
                       "-p", "127.0.0.1::5432", "--tmpfs", "/var/lib/postgresql/data", "postgres:15"], env=env)
        if started.returncode:
            raise RuntimeError("Cannot start isolated PostgreSQL")
        created = True
        for _ in range(40):
            if run(["docker", "exec", name, "pg_isready", "-h", "127.0.0.1", "-U", "postgres", "-d", "verification"]).returncode == 0:
                break
            time.sleep(0.5)
        else:
            raise RuntimeError("PostgreSQL startup timed out")
        for service in ("user", "task", "lab", "execution", "resource"):
            path = ROOT / f"agent-training-backend/agent-training-service/service-{service}/src/main/resources/schema.sql"
            content = path.read_bytes()
            report["schema_sha256"][service] = hashlib.sha256(content).hexdigest()
            sql(content.decode("utf-8"))
        # 老库的通用更新时间触发器仍被业务表使用；收回直接 EXECUTE 不影响正常触发。
        sql("CREATE FUNCTION update_updated_at_column() RETURNS trigger LANGUAGE plpgsql AS "
            "'BEGIN NEW.updated_at = CURRENT_TIMESTAMP; RETURN NEW; END;'; "
            "CREATE TRIGGER legacy_updated_at BEFORE UPDATE ON users "
            "FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();")
        sql('CREATE EXTENSION "uuid-ossp"; ALTER TABLE users ALTER COLUMN id SET DEFAULT uuid_generate_v4();')
        # 事务失败不能留下半创建的账号或授权。
        sql("CREATE ROLE agent_task LOGIN;")
        sql(build_sql("apply"), expect_error="existing runtime role")
        assert sql("SELECT count(*) FROM pg_roles WHERE rolname='agent_user';") == "0"
        sql("DROP ROLE agent_task; CREATE TABLE unexpected_relation(id int);")
        sql(build_sql("apply"), expect_error="unclassified relations")
        sql("DROP TABLE unexpected_relation;")
        sql("CREATE FUNCTION unsafe_fn() RETURNS int LANGUAGE sql SECURITY DEFINER AS 'SELECT 1';")
        sql(build_sql("apply"), expect_error="public function")
        sql("DROP FUNCTION unsafe_fn();")
        passed("unsafe roles, unknown tables/functions rejected before mutation")

        sql(build_sql("apply"))
        sql(build_sql("apply"))
        for role, secret in credentials.items():
            sql(f"ALTER ROLE {role} LOGIN PASSWORD '{secret}';")
            assert sql("SELECT current_user;", role) == role
        passed("idempotent apply and five independent password logins")

        # 模型额度改存 Redis。新库不建表，升级只撤销旧账号权限，不删除历史数据。
        assert sql("SELECT to_regclass('public.model_quota_call') IS NULL "
                   "AND to_regclass('public.model_quota_hour') IS NULL;") == "t"
        sql("CREATE TABLE model_quota_call(tokens bigint); INSERT INTO model_quota_call VALUES (31);"
            "CREATE TABLE model_quota_hour(tokens bigint); INSERT INTO model_quota_hour VALUES (31);"
            "GRANT SELECT, INSERT, UPDATE, DELETE ON model_quota_call TO agent_resource;")
        sql(build_sql("check"), expect_error="invalid SELECT on model_quota_call")
        sql(build_sql("apply"))
        sql("GRANT SELECT(tokens) ON model_quota_hour TO agent_resource;")
        sql(build_sql("check"), expect_error="unexpected column grant on model_quota_hour")
        sql(build_sql("apply"))
        for table in ("model_quota_call", "model_quota_hour"):
            assert sql(f"SELECT tokens FROM {table};") == "31"
            sql(denied(f"SELECT tokens FROM {table}"), "agent_resource")
        passed("legacy quota data preserved without table or column privileges for runtime roles")

        # 真实 INSERT/JSONB/触发器/行锁/序列，以及五个服务各自的读写。
        sql("""INSERT INTO users(username) VALUES ('isolation-student');
               INSERT INTO audit_log(action) VALUES ('ROLE_ISOLATION');
               UPDATE users SET email='isolation@example.invalid' WHERE username='isolation-student';
               SELECT id FROM audit_log;""", "agent_user")
        task, version, student, progress, run_id = [str(uuid.uuid4()) for _ in range(5)]
        sql(f"""BEGIN;
            INSERT INTO task_repository(id,name,workflow_mode) VALUES ('{task}','隔离验收','workflow');
            SELECT id FROM task_repository WHERE id='{task}' FOR UPDATE;
            INSERT INTO task_publication(id,task_id,snapshot,published_at)
            VALUES ('{version}','{task}','{{"id":"{task}","publishedVersionId":"{version}"}}',now());
            UPDATE task_repository SET published_version_id='{version}',publish_status='PUBLISHED' WHERE id='{task}';
            COMMIT;""", "agent_task")
        sql(f"""INSERT INTO student_workflow(id,user_id,task_id,graph_data) VALUES
              ('{progress}','{student}','{task}','{{"nodes":[],"edges":[]}}');
            UPDATE student_workflow SET graph_data='{{"nodes":[],"edges":[{{"id":"saved-edge"}}]}}'
              WHERE id='{progress}';
            INSERT INTO lab_workflow_run(id,progress_id,user_id,task_id,task_version_id,mode,request_id,
              request_hash,graph_revision,graph_data,status,reconcile_at)
              VALUES ('{run_id}','{progress}','{student}','{task}','{version}','experiment',gen_random_uuid(),
              'hash',1,'{{}}','RUNNING',now());
            UPDATE lab_workflow_run SET dag_token=gen_random_uuid(),
                dag_input='{{}}',dag_bindings='{{}}',dag_lease_until=now(),dag_attempts=1 WHERE id='{run_id}';
            INSERT INTO lab_run_queue_event(run_id,event_type,dag_node_id,dag_fingerprint,data)
                VALUES ('{run_id}','node_started','s','v1','{{}}');
            INSERT INTO lab_run_queue_control VALUES (1,32,4) ON CONFLICT(id) DO UPDATE SET max_active=4;
            UPDATE lab_workflow_run SET status='SUCCEEDED' WHERE id='{run_id}';
            INSERT INTO lab_workflow_submission(submitted_run_id) VALUES ('{run_id}');
            BEGIN; SELECT id FROM lab_workflow_run FOR UPDATE SKIP LOCKED; COMMIT;
            """, "agent_lab")
        assert sql(f"SELECT graph_revision || ':' || (graph_data->'edges'->0->>'id') FROM student_workflow WHERE id='{progress}';",
                   "agent_lab") == "1:saved-edge"
        assert sql("SELECT submitted_run_id FROM lab_workflow_submission;", "agent_lab") == run_id
        sql(f"""INSERT INTO execution_trace(id,user_id,task_id,task_version_id,status)
                   VALUES ('{run_id}','{student}','{task}','{version}','SUCCEEDED');
            INSERT INTO execution_snapshot(execution_trace_id,user_id,task_id,node_id,node_index,snapshot_data)
                   VALUES ('{run_id}','{student}','{task}','end',0,'{{}}');
            UPDATE execution_trace SET outputs='{{"result":true}}' WHERE id='{run_id}';""", "agent_execution")
        assert sql("SELECT count(*) FILTER (WHERE status='SUCCEEDED')::numeric / NULLIF(count(*),0) FROM execution_trace;",
                   "agent_execution") == "1.00000000000000000000"
        sql(f"""INSERT INTO student_dataset(user_id,dataset_id,dataset_name) VALUES ('{student}','isolation','隔离验收');
               UPDATE student_dataset SET description='verified' WHERE dataset_id='isolation';
               DELETE FROM student_dataset WHERE dataset_id='isolation';""", "agent_resource")
        passed("owned CRUD, publication transaction, saved edge/revision, audit sequence and statistics")

        cross_checks = 0
        for role, own_tables in OWNERSHIP.items():
            probes = []
            for other, tables in OWNERSHIP.items():
                if other == role:
                    continue
                for table in tables:
                    # 避开 GENERATED ALWAYS 字段的语法级拒绝，确保断言的确是权限错误。
                    column = sql(f"SELECT attname FROM pg_attribute WHERE attrelid='public.{table}'::regclass "
                                 "AND attnum>0 AND NOT attisdropped AND attidentity='' AND attgenerated='' ORDER BY attnum LIMIT 1;")
                    for statement in (f"SELECT * FROM {table}", f"UPDATE {table} SET {column}={column} WHERE false",
                                      f"DELETE FROM {table} WHERE false", f"INSERT INTO {table}({column}) SELECT NULL WHERE false"):
                        probes.append(denied(statement))
                        cross_checks += 1
            own = own_tables[0]
            for statement in (f"TRUNCATE {own}", f"ALTER TABLE {own} ADD COLUMN forbidden int", f"DROP TABLE {own}",
                              "CREATE TABLE forbidden(id int)", "CREATE TEMP TABLE forbidden(id int)",
                              "CREATE SCHEMA forbidden", "SET ROLE postgres"):
                probes.append(denied(statement))
            sql("\n".join(probes), role)
        report["cross_service_denied_operations"] = cross_checks
        sql(denied("UPDATE task_publication SET snapshot='{}'") + denied("DELETE FROM task_publication"), "agent_task")
        sql(denied("UPDATE lab_workflow_submission SET submitted_at=now()")
            + denied("DELETE FROM lab_workflow_submission"), "agent_lab")
        sql(denied("SELECT setval('audit_log_id_seq',1)"), "agent_user")
        sql(denied("SELECT nextval('audit_log_id_seq')"), "agent_lab")
        passed(f"{cross_checks} cross-service SQL attempts plus DDL, privilege escalation and snapshot deletion denied")

        exam, exam_progress, exam_run, exam_owner = [str(uuid.uuid4()) for _ in range(4)]
        sql(f"""BEGIN;
            INSERT INTO task_exam(id,owner_id,title,starts_at,ends_at)
              VALUES ('{exam}','{exam_owner}','隔离考试',now()-interval '1 hour',now()+interval '1 hour');
            INSERT INTO task_exam_question(exam_id,task_id,version_id,title,ordinal,max_points)
              VALUES ('{exam}','{task}','{version}','测试题',0,30);
            INSERT INTO task_exam_candidate VALUES ('{exam}','{student}',1);
            COMMIT;""", "agent_task")
        sql(f"""BEGIN;
            INSERT INTO lab_exam(id,owner_id,title,starts_at,ends_at)
              VALUES ('{exam}','{exam_owner}','隔离考试',now()-interval '1 hour',now()+interval '1 hour');
            INSERT INTO lab_exam_question VALUES ('{exam}','{task}','{version}','测试题',0,30);
            INSERT INTO lab_exam_candidate(exam_id,student_id,seat) VALUES ('{exam}','{student}',1);
            INSERT INTO student_workflow(id,user_id,task_id,task_version_id,exam_id)
              VALUES ('{exam_progress}','{student}','{task}','{version}','{exam}');
            INSERT INTO lab_workflow_run(id,progress_id,user_id,task_id,task_version_id,mode,request_id,
              request_hash,graph_revision,graph_data,status,reconcile_at)
              VALUES ('{exam_run}','{exam_progress}','{student}','{task}','{version}','standard',
                      '{exam_run}','check',0,'{{}}','SUCCEEDED',now());
            INSERT INTO lab_workflow_submission(submitted_run_id) VALUES ('{exam_run}');
            INSERT INTO lab_workflow_evaluation(submitted_run_id,evaluation_type,status,total_cases,case_results)
              VALUES ('{exam_run}','GENERIC','RUNNING',2,'[{{"status":"PASSED"}}]');
            COMMIT;""", "agent_lab")
        assert sql(f"SELECT count(*) FROM lab_exam_score_event WHERE exam_id='{exam}';", "agent_lab") == "0"
        # 未判完时将 FAILED 修正为 ERROR。只通知学生，回滚不留下事件。
        incomplete = f"UPDATE lab_workflow_evaluation SET status='FAILED' WHERE submitted_run_id='{exam_run}'"
        notices = f"SELECT concat_ws(':',kind,verdict) FROM lab_submission_notice_outbox WHERE submitted_run_id='{exam_run}' ORDER BY occurred_at"
        sql("BEGIN; " + incomplete + "; ROLLBACK;", "agent_lab")
        assert sql(notices, "agent_lab") == "SUBMITTED"
        sql(incomplete, "agent_lab")
        assert sql(notices, "agent_lab").splitlines() == ["SUBMITTED", "RESULT_READY:ERROR"]
        assert sql(f"SELECT recipient_id FROM lab_submission_notice_outbox WHERE exam_id='{exam}' AND verdict='ERROR'", "agent_lab") == student
        sql(f"""UPDATE lab_workflow_evaluation SET status='FAILED',
              case_results='[{{"status":"PASSED"}},{{"status":"FAILED"}}]'
              WHERE submitted_run_id='{exam_run}';""", "agent_lab")
        # 相同结论迟到或重复写回，已结算的答卷仍只有一条分数事件。
        sql(f"UPDATE lab_workflow_evaluation SET status=status WHERE submitted_run_id='{exam_run}';", "agent_lab")
        assert sql(f"SELECT score FROM lab_exam_candidate WHERE exam_id='{exam}';", "agent_lab") == "1500"
        assert sql(f"SELECT count(*) FROM lab_exam_score_event WHERE exam_id='{exam}';", "agent_lab") == "1"
        assert sql(notices, "agent_lab").splitlines() == ["SUBMITTED", "RESULT_READY:ERROR", "RESULT_READY:FAILED"]
        sql(denied("SELECT * FROM lab_submission_notice_outbox"), "agent_user")
        sql(denied("SELECT * FROM user_submission_notice"), "agent_lab")
        passed("exam notice transitions follow settled status, transaction rollback and service ownership")
        assert sql("SELECT max_active FROM lab_evaluation_budget WHERE id=1;", "agent_lab") == "1"
        sql(denied("UPDATE lab_evaluation_budget SET max_active=4"), "agent_lab")
        # 用正式 Lab 登录校验逐例调度所需的写权限；回滚测试行以保留已经结算的答卷。
        sql(f"""BEGIN;
            INSERT INTO lab_workflow_evaluation_case(submitted_run_id,case_index) VALUES ('{exam_run}',0);
            UPDATE lab_workflow_evaluation_case SET status='RUNNING' WHERE submitted_run_id='{exam_run}';
            DELETE FROM lab_workflow_evaluation_case WHERE submitted_run_id='{exam_run}';
            ROLLBACK;""", "agent_lab")
        sql(denied("SELECT result FROM lab_workflow_evaluation_case"), "agent_task")
        # 评分输入比调度行活得更久，Lab 只能追加，不能用重试结果改写原答案。
        sql(f"""BEGIN;
            INSERT INTO lab_evaluation_answer(submitted_run_id,case_index,task_version_id,policy_hash,input_hash,material)
            VALUES ('{exam_run}',0,'{uuid.uuid4()}','policy','hash','{{}}');
            SELECT material FROM lab_evaluation_answer WHERE submitted_run_id='{exam_run}';
            ROLLBACK;""", "agent_lab")
        sql(denied("UPDATE lab_evaluation_answer SET material='{}'"), "agent_lab")
        sql(denied("DELETE FROM lab_evaluation_answer"), "agent_lab")
        sql(denied("SELECT material FROM lab_evaluation_answer"), "agent_task")
        sql(f"""BEGIN;
            INSERT INTO lab_knowledge_trial(owner_id,run_id,request_hash,status)
            VALUES ('{student}','{uuid.uuid4()}','hash','RUNNING');
            UPDATE lab_knowledge_trial SET status='UNKNOWN',node_log=NULL WHERE owner_id='{student}';
            DELETE FROM lab_knowledge_trial WHERE owner_id='{student}';
            ROLLBACK;""", "agent_lab")
        sql(denied("SELECT execution FROM lab_knowledge_trial"), "agent_task")
        sql(denied("SELECT dag_input,dag_bindings FROM lab_workflow_run"), "agent_task")
        sql(denied("SELECT node_log FROM lab_knowledge_trial"), "agent_execution")
        public_test = str(uuid.uuid4())
        sql(f"INSERT INTO lab_exam(id,owner_id,title,starts_at,public_test) VALUES ('{public_test}','{student}','公开测试',now(),true);", "agent_lab")
        for _ in range(2):
            sql(f"INSERT INTO lab_exam_candidate(exam_id,student_id,entered_at) VALUES ('{public_test}','{student}',now()) ON CONFLICT(exam_id,student_id) DO NOTHING;", "agent_lab")
        assert sql(f"SELECT count(*) FROM lab_exam_candidate WHERE exam_id='{public_test}' AND seat>0;", "agent_lab") == "1"
        sql(denied("SELECT nextval('lab_test_participant_seq')"), "agent_task")
        passed("public participation allocates one number with the restricted Lab login; Task cannot consume the sequence")
        sql(denied("UPDATE task_exam_question SET max_points=1"), "agent_task")
        sql(denied("UPDATE lab_exam_score_event SET score=0"), "agent_lab")
        passed("exam paper and score events are append-only; restricted Lab login settles an actual partial score")

        # 人为制造授权依赖，让 apply 在收权中途失败；前面已执行的收权也必须回滚。
        sql("GRANT CREATE ON SCHEMA public TO PUBLIC; GRANT SELECT ON users TO agent_task WITH GRANT OPTION;"
            "SET ROLE agent_task; GRANT SELECT ON users TO agent_execution; RESET ROLE;")
        sql(build_sql("apply"), expect_error="dependent privileges exist")
        assert sql("SELECT has_schema_privilege('agent_user','public','CREATE');") == "t"
        assert sql("SELECT has_table_privilege('agent_execution','users','SELECT');") == "t"
        sql("REVOKE SELECT ON users FROM agent_task CASCADE; REVOKE CREATE ON SCHEMA public FROM PUBLIC;")
        sql("CREATE ROLE isolation_test_group NOLOGIN; GRANT isolation_test_group TO agent_task;")
        sql(build_sql("apply"), expect_error="existing runtime role")
        sql("REVOKE isolation_test_group FROM agent_task; DROP ROLE isolation_test_group;")
        sql(build_sql("apply"))
        passed("mid-apply failure rolls back earlier revocations; role membership is rejected")

        # 刻意植入常见的历史授权泄漏，check 必须发现，apply 必须修复。
        for grant in ("GRANT SELECT ON users TO PUBLIC", "GRANT SELECT(username) ON users TO agent_task",
                      "GRANT SELECT(username) ON users TO agent_user WITH GRANT OPTION",
                      "GRANT USAGE ON SEQUENCE audit_log_id_seq TO agent_lab",
                      "ALTER DEFAULT PRIVILEGES GRANT SELECT ON TABLES TO PUBLIC",
                      "ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT UPDATE ON TABLES TO agent_lab"):
            sql(grant)
            sql(build_sql("check"), expect_error="role_isolation:")
            sql(build_sql("apply"))
        sql("CREATE TABLE future_table(id bigint GENERATED ALWAYS AS IDENTITY);"
            "CREATE FUNCTION future_function() RETURNS int LANGUAGE sql AS 'SELECT 1';")
        for role in OWNERSHIP:
            sql(denied("SELECT * FROM future_table") + denied("SELECT nextval('future_table_id_seq')")
                + denied("SELECT future_function()"), role)
        sql("DROP TABLE future_table; DROP FUNCTION future_function();")
        passed("PUBLIC, column, sequence and default privilege leaks detected and repaired; future objects stay private")
        cli = run([os.sys.executable, str(ROOT / "scripts/database/service_roles.py"), "check", "--container", name,
                   "--database", "verification", "--admin-user", "postgres"])
        assert cli.returncode == 0, "CLI check failed"

        port = run(["docker", "port", name, "5432/tcp"]).stdout.strip().rsplit(":", 1)[1]
        env = {**os.environ, "ROLE_ISOLATION_TEST_JDBC_URL": f"jdbc:postgresql://127.0.0.1:{port}/verification"}
        for role, secret in credentials.items():
            env["ROLE_ISOLATION_TEST_" + role.upper() + "_PASSWORD"] = secret
        maven = shutil.which("mvn.cmd" if os.name == "nt" else "mvn")
        if not maven:
            raise RuntimeError("Maven is required for startup guard regression tests")
        # 后台写日志，避免长时间调用阻塞进度信息。命令行不包含任何测试密码。
        with (CACHE / "maven.log").open("w", encoding="utf-8") as log:
            maven_started = time.time()
            process = subprocess.Popen([maven, "-o", "-q", "-f", str(backend / "pom.xml"),
                                        "-pl", "agent-training-common", "-am", "test"], stdout=log, stderr=subprocess.STDOUT, env=env)
            while process.poll() is None:
                time.sleep(1)
            if process.returncode:
                raise RuntimeError("Startup guard regression failed; see .cache/database-isolation/maven.log")
        passed("Spring startup guard: default profile, missing datasource, correct/wrong/elevated identity and real PostgreSQL logins")
        suites = []
        for path in backend.glob("**/target/surefire-reports/TEST-*.xml"):
            if path.stat().st_mtime < maven_started:
                continue
            suite = ET.parse(path).getroot()
            suites.append({"name": suite.attrib["name"], **{key: int(suite.attrib.get(key, 0))
                           for key in ("tests", "failures", "errors", "skipped")}})
        report["spring_tests"] = suites
        report["passed"] = True
    finally:
        if created:
            assert re.fullmatch(r"agent-db-isolation-[0-9a-f]{8}", name)
            cleanup = run(["docker", "rm", "-f", name])
            report["temporary_container_removed"] = cleanup.returncode == 0
        report["finished_at"] = dt.datetime.now().astimezone().isoformat()
        report_file.parent.mkdir(parents=True, exist_ok=True)
        report_file.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--report", type=Path, default=CACHE / "verification.json")
    parser.add_argument("--backend", type=Path, default=ROOT / "agent-training-backend", help="可指定独立构建副本")
    args = parser.parse_args()
    verify(args.report.resolve(), args.backend.resolve())
