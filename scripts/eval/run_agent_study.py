"""用一次性 PostgreSQL 和固定延迟的本地模型替身执行三组配对实验。"""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
from uuid import uuid4

from summarize_agent_runtime import summarize


ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/runtime"))
from verify_release_smoke import database, require_local_docker


def run(directory, pairs):
    if pairs < 2:
        raise ValueError("至少需要两组样本来交替执行顺序")
    maven = shutil.which("mvn.cmd" if os.name == "nt" else "mvn")
    if not maven:
        raise RuntimeError("请先安装 Maven 和 JDK 17")
    require_local_docker()
    # 本轮只接收新目录。即使集成测试被跳过，也不能拿上次 target 中的数字生成报告。
    directory.mkdir(parents=True, exist_ok=False)
    with database(b"SELECT 1;") as (_, config):
        env = {**os.environ, "AGENT_STUDY_DIR": str(directory.resolve()),
               "LAB_RUN_TEST_JDBC_URL": config["SPRING_DATASOURCE_URL"] + "?sslmode=disable",
               "LAB_RUN_TEST_DB_PASSWORD": config["SPRING_DATASOURCE_PASSWORD"]}
        subprocess.run([
            maven, "-o", "-B", "-ntp", "-f", "agent-training-backend/pom.xml",
            "-pl", "agent-training-service/service-lab", "-am", f"-Dagent.study.pairs={pairs}",
            "-Dtest=StudentRunPostgresTest#pairedEditAndRecovery,WorkflowDagTest#pairedFanOut",
            "-Dsurefire.failIfNoSpecifiedTests=false", "test"
        ], cwd=ROOT, env=env, check=True)
    result = summarize(directory)
    if any(result[item]["pairs"] != pairs for item in ("edit", "recovery", "fanOut")):
        raise ValueError("完成的组数与指定组数不一致")
    (directory / "summary.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    print("实验结果", directory / "summary.json")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pairs", type=int, default=24)
    parser.add_argument("--output", type=Path, default=ROOT / ".cache" / ("agent-study-" + uuid4().hex[:12]))
    options = parser.parse_args()
    run(options.output, options.pairs)
