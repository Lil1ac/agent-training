"""平台专用库的服务账号隔离；不处理密码，不自动执行结构迁移。

plan 只输出授权清单；apply 在一个事务内收紧权限并自检；check 只检查。
连接必须显式指定数据库和维护账号。原生 psql 可用 PGPASSFILE/PGPASSWORD，
Docker 模式使用指定容器内的 psql，不读取项目 .env 或探测日常数据库。
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import re
import subprocess

DIRECTORY = Path(__file__).resolve().parent
OWNERSHIP = json.loads((DIRECTORY / "ownership.json").read_text(encoding="utf-8"))
RETIRED = json.loads((DIRECTORY / "retired-tables.json").read_text(encoding="utf-8"))


def privileges(table: str) -> str:
    if table == "lab_evaluation_budget":
        return "SELECT"
    # 已发布的试卷、任务快照、交卷引用和成绩事件只追加。运行账号仅维护可变的成绩汇总。
    append_only = {"task_publication", "lab_workflow_submission", "task_exam", "task_exam_question",
                   "task_exam_candidate", "lab_exam_score_event"}
    return "SELECT,INSERT" if table in append_only else "SELECT,INSERT,UPDATE,DELETE"


def build_sql(mode: str) -> str:
    if mode not in ("apply", "check"):
        raise ValueError("Unsupported database action")
    rows = []
    for role, tables in OWNERSHIP.items():
        for table in tables:
            if not all(re.fullmatch(r"[a-z][a-z0-9_]*", value) for value in (role, table)):
                raise ValueError("Invalid ownership identifier")
            rows.append(f"('{table}','{role}','{privileges(table)}')")
    # 临时清单只在维护连接内存在；角色创建、收权、授权和检查任一失败即回滚。
    sql = r"""\set ON_ERROR_STOP on
\set VERBOSITY terse
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';
SELECT pg_advisory_xact_lock(20261112, 8080);
CREATE TEMP TABLE service_table_owner (
    table_name text PRIMARY KEY, role_name text NOT NULL, privileges text NOT NULL
) ON COMMIT DROP;
INSERT INTO service_table_owner VALUES
""" + ",\n".join(rows) + ";\n"
    sql += "CREATE TEMP TABLE service_retired_table(table_name text PRIMARY KEY) ON COMMIT DROP;\n"
    for table in RETIRED:
        if not re.fullmatch(r"[a-z][a-z0-9_]*", table):
            raise ValueError("Invalid retired table identifier")
        sql += f"INSERT INTO service_retired_table VALUES ('{table}');\n"
    sql += (DIRECTORY / "preflight.sql").read_text(encoding="utf-8")
    if mode == "apply":
        sql += (DIRECTORY / "apply.sql").read_text(encoding="utf-8")
    sql += (DIRECTORY / "check.sql").read_text(encoding="utf-8")
    return sql + ("\nCOMMIT;\n" if mode == "apply" else "\nROLLBACK;\n")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("plan", "apply", "check"))
    parser.add_argument("--database")
    parser.add_argument("--admin-user")
    parser.add_argument("--container", help="显式指定 PostgreSQL 容器；使用容器内本地连接")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=5432)
    args = parser.parse_args()
    if args.action == "plan":
        print(json.dumps({"roles": OWNERSHIP, "snapshot_permissions": "SELECT, INSERT",
                          "new_roles": "NOLOGIN; use psql \\password then ALTER ROLE ... LOGIN",
                          "scope": "dedicated platform database, public schema"}, ensure_ascii=False, indent=2))
        return
    if not args.database or not args.admin_user:
        parser.error("apply/check 必须指定 --database 和 --admin-user")
    if args.database in ("postgres", "template0", "template1"):
        parser.error("不能在 PostgreSQL 系统数据库执行")
    command = ["psql", "-X", "-q", "-A", "-t", "-w", "-v", "ON_ERROR_STOP=1",
               "-U", args.admin_user, "-d", args.database]
    if args.container:
        command = ["docker", "exec", "-i", args.container, *command]
    else:
        command += ["-h", args.host, "-p", str(args.port)]
    result = subprocess.run(command, input=build_sql(args.action), text=True,
                            encoding="utf-8", capture_output=True)
    if result.returncode:
        # 不回显连接诊断或原始 SQL，防止外部连接参数/自定义函数错误携带敏感信息。
        reason = re.search(r"role_isolation:[^\r\n]*", result.stderr)
        raise SystemExit(reason.group(0) if reason else "数据库权限操作失败并已回滚；请由维护人员检查目标库与连接配置")
    print(json.dumps({"action": args.action, "database": args.database, "verified": True,
                      "roles": list(OWNERSHIP), "tables": sum(map(len, OWNERSHIP.values())),
                      "passwords_changed": False}, ensure_ascii=False))


if __name__ == "__main__":
    main()
