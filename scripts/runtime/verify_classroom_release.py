"""在隔离环境验收工作流、标准演练和交卷评分。"""

import argparse
import json
import sys
from contextlib import ExitStack
from pathlib import Path
from tempfile import TemporaryDirectory

import httpx

from release_classroom_platform import ROOT, classroom_platform, snapshot_packages
from verify_training_task_config import verify


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--backend", type=Path, default=ROOT / "agent-training-backend",
                        help="已经完成 Maven verify 的后端目录")
    args = parser.parse_args()
    if not __debug__:
        parser.error("实训验收需启用 Python 断言，请移除 -O 或 PYTHONOPTIMIZE")
    backend = args.backend.resolve()
    cache = ROOT / ".cache"
    cache.mkdir(exist_ok=True)
    with ExitStack() as resources:
        directory = resources.enter_context(TemporaryDirectory(prefix="classroom-jars-", dir=cache))
        jars, packages = snapshot_packages(backend, Path(directory))
        print("正在启动候选发布包和测试数据库", file=sys.stderr, flush=True)
        platform = resources.enter_context(classroom_platform(jars))
        with httpx.Client(base_url=platform.gateway_url + "/agent/api", timeout=60, trust_env=False) as client:
            print("正在验证发布、两份交卷的评分和重置后的证据", file=sys.stderr, flush=True)
            result = verify(client, teacher_headers=platform.teacher_headers, check_grading=True)

    # 等资源清理成功后才输出通过记录。凭据仅在本轮内存中流转。
    print(json.dumps({"passed": True, "jarSha256": packages, "classroom": result}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
