---
name: training-task-builder
description: 用平台工作流和教学配方生成在线实训系统可导入的任务草稿，包含学生模板、参考答案、标准演练步骤和公开用例。
---

# 生成实训任务

1. 从 [会议纪要工作流](../../../scripts/runtime/fixtures/training-task/meeting-notes.flow.json) 或 [AI 计划样例](../../../agent-training-backend/agent-training-service/service-task/src/main/resources/task-ai/example-plan.json) 开始。输入工作流使用 UTF-8 JSON，根对象包含 `flowVersion`（`training.flow/1`）和 `graph`。每条边声明 `source`、`target` 和 `port`。教学生成器只编排一条从开始到结束的线性链，中间支持模板转换和大模型节点。
2. 参照 [教学配方](../../../scripts/runtime/fixtures/training-task/meeting-notes.recipe.json) 选择要让学生添加的节点和配置的字段。`omitNodes` 使用节点 ID。`clearFields` 还需给出 `fieldPath`。挖空之后检查引用，确保模板不会引用已移除的节点。公开示例仅使用合成数据，隐藏评分输入单独配置。
3. 在仓库根目录运行生成器。输出路径与两份输入文件分开。

```powershell
python -X utf8 .agents/skills/training-task-builder/scripts/build_task.py scripts/runtime/fixtures/training-task/meeting-notes.flow.json scripts/runtime/fixtures/training-task/meeting-notes.recipe.json meeting-notes.task.json
```

4. 在任务管理中导入生成的 JSON，核对学生模板、参考图和演练步骤。存在模型节点时从平台目录中选定模型。导入只创建草稿，发布前应检查示例运行和评分规则。

服务端以 `--stdin` 调用同一生成器，输入对象含 `dsl` 和 `recipe`。生成规则见 [教学提示词](../../../agent-training-backend/agent-training-service/service-task/src/main/resources/task-ai/generate.md)。
