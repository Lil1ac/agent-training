# 在线实训系统的 Agent 实验

从仓库根目录运行。结果示例、误判样本与适用范围见[实验记录](../../docs/verification/agent-runtime/README.md)。真实模型只在 `live` 模式和[校方联调入口](../runtime/README.md#华东师大模型)中使用。常规测试和本地统计不需要密钥。

## 离线复核

从仓库根目录执行下面的测试即可只读核对已归档的结果。它会复算两轮执行对照、检查题集摘要和盲审表、从逐条评分重算开发集与留出集报告，并对照联调记录核算交卷用量和长目录决策次数。无需编译、联网或配置密钥。

```powershell
python -B -X utf8 -m unittest discover -s scripts/eval -p "test*.py"
```

若要重新生成汇总，可在实验目录副本上运行以下命令。

```powershell
$copy = Join-Path -Path '.cache' -ChildPath ("agent-report-" + [guid]::NewGuid())
New-Item -ItemType Directory -Path '.cache' -Force | Out-Null
Copy-Item -LiteralPath docs/verification/agent-runtime -Destination $copy -Recurse -ErrorAction Stop
python -B -X utf8 scripts/eval/summarize_agent_runtime.py $copy
python -B -X utf8 scripts/eval/calibrate_agent.py report "$copy/development"
python -B -X utf8 scripts/eval/calibrate_agent.py report "$copy/holdout"
```

脚本在输入目录重建 `summary.json` 或 `report.json`。做人工盲审或保留旧报告时请先复制到新目录。`scores.jsonl` 的键为样本、实验组和轮次，缺失或重复都会停止统计。`ERROR` 单列。`consistentDecisions` 要求多轮有效结论完全相同，`consistentIncludingErrors` 也会计算多次都无法判定的样本。

## 三组运行对照

本机需要 JDK 17、Maven、Python 3.10+、Docker 以及 `postgres:15` 镜像。先用 `mvn -f agent-training-backend/pom.xml clean verify` 准备 Maven 依赖。运行时使用本地 Maven 缓存、独立数据库、25 ms 模型替身和新建的结果目录。运行测试会更新 Lab 模块的 `target`，避免同时在同一路径构建其他版本。

```powershell
python -B -X utf8 scripts/eval/run_agent_study.py --pairs 24
```

默认写入 `.cache/agent-study-<随机值>/`，也可以用 `--output` 指定不存在的目录。`fan-out.json` 比较同一 DAG 的 1 个与 4 个工作线程。`edit-recovery.json` 比较修改最后一条提示词后的全量和增量执行，以及已确认首个模型结果后放弃原单重跑和同单恢复。两条测试分别负责验证最终值、调用次数和计量。保留各轮原始微秒数，略过预热轮后交替执行顺序。耗时不含最初受理和排队。

## 真实模型评分

需要[运行时依赖](../runtime/README.md#平台工作流)、项目根目录已忽略的 `.env` 和授权的校方密钥。仅用合成数据。构建时的 `AgentCalibrationTest` 运行受控的学生决策脚本，实际执行工具和过程规则，将证据写入 `service-lab/target`。修改样本后重新构建。请用同一次构建的六个服务包与证据。

```powershell
mvn -f agent-training-backend/pom.xml clean verify
# 两条命令分别会发起 144 次、72 次真实评分。按需选择并使用不同的新目录。
python -B -X utf8 scripts/eval/calibrate_agent.py live .cache/grade-dev --model ecnu-plus --split development --rounds 3
python -B -X utf8 scripts/eval/calibrate_agent.py live .cache/grade-holdout --model ecnu-plus --split holdout --rounds 3
```

- [开发集](../../agent-training-backend/agent-training-service/service-lab/src/test/resources/agent-cases.json)有 24 份作答，[留出集](../../agent-training-backend/agent-training-service/service-lab/src/test/resources/agent-holdout.json)有 12 份。`--rounds` 可取 1 至 5。每轮随机打乱两个实验组与全部样本，种子固定。`dataset.json` 保存样本、模型、轮次与包摘要。
- `answer` 仅用答案进行语义判断。`trajectory` 还提供实际动作与允许路径，请模型同时判断答案和过程。`gated` 从本地回放过程规则，仅在规则通过时沿用同一样本同一轮的 `answer` 结论和用量。这组不会额外发出请求。
- `synthetic` 的通过条件是答案与过程都合格。`answerOnlyQuality` 单独检查 `answer` 对答案本身的判断，避免把看不到工具过程造成的误放算作答题能力不足。
- 试判借用会议纪要练习的三个文本字段承载答案、问题和轨迹，模型也能看到原始输入。模板格式会影响判断。真实交卷及调用次数另用 `verify_ecnu_workflow.py --live --agent-grading` 核实。
- 请求发出前写 `progress.json`，返回后通过本轮独占的 Redis 容器核对凭据池新增记录，确认仅有一次匹配的后台评分，追加逐例记录并落盘。使用容器内置的 `redis-cli`，不用本机日常 Redis。收到拒绝、结算状态未知或请求数量不符时会停止，已有目录不会覆盖或自动续跑。`micros` 是按本地计价快照估算的百万分之一 credit，不能据此推断校方实际扣费。`tokens` 在计量缺失时可能是估计值，需同时看 `usage`。
- 开发样本与留出样本分别汇报。若据留出集改动判题逻辑，应另建新的留出集。相同样本跑多轮只用来检查稳定性，不能当作更多独立作答。

## 独立盲审

向两位评审分别提供同一份 `blind.csv`，隐藏构造标签、模型结论和原始编号。评审需独立核对答案和允许路径，在 `verdict` 填写 `PASSED` 或 `FAILED`，可在 `reason` 填理由。空白表示未定。对有分歧且两人都已表态的作答，可另给仲裁人提供同格式的第三份表。不要把模型结果抄为人工标签。

```powershell
python -B -X utf8 scripts/eval/calibrate_agent.py report .cache/grade-holdout --review .cache/review-a.csv --review .cache/review-b.csv --arbitrate .cache/review-c.csv
```

`--arbitrate` 可省略。`human` 下只统计两位评审达成一致或完成仲裁的样本，未解决的编号单列。无人工复核时仅报告合成标签。评审表应单独保管，不写入真实学员资料。
