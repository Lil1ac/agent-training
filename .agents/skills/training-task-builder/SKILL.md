---
name: training-task-builder
description: 根据 Dify 工作流和教学目标生成 Agent 实训平台可导入的任务草稿配置，包含学生模板、参考工作流、标准演练步骤和建议测试。Use when the user asks to create an 实训任务, configure 标准演练, or turn a Dify workflow into a teaching task.
---

# 实训任务创建

输入是 Dify 工作流 DSL 和教学目标，产出是教师页可导入的任务配置 JSON。标准演练的模板图用于初始化学生画布，参考工作流用于教师检查完整方案。

1. 明确学生要练的节点、连线或参数，以及一组可手动验证的输入和预期输出。已有 DSL 时直接使用。缺少 DSL 时参考 [Dify DSL App Builder](../dify-auto-create-workflow-skill/dify-dsl-app-builder/SKILL.md) 的本地生成流程。
2. 为现有 DSL 写教学配方，参照 [会议纪要配方](../../../scripts/runtime/fixtures/training-task/meeting-notes.recipe.json)。用答案图里的节点 ID 选择练习内容。
3. 从仓库根目录运行生成器。默认使用 UTF-8，YAML 输入需要 PyYAML，同结构的 JSON DSL 使用 Python 标准库即可。

```powershell
python .agents/skills/training-task-builder/scripts/build_task.py <工作流DSL> <教学配方JSON> <输出任务JSON>
```

4. 检查生成结果。学生模板中的教学缺口要与步骤对应，连线完成后才能在属性面板选择上游变量。样例输入名应与开始节点声明一致。若有模型依赖，记录教师需要选择或检查的模型。
5. 交付 JSON 和练习概述。教师在任务配置页点击「创建任务」，选择「导入任务配置 JSON」，预览并创建草稿，再通过原有流程编辑、检查和发布。将验证结果区分为配置校验和实际运行。

## 教学配方

| 字段 | 用途 |
| --- | --- |
| `name`、`description` | 任务名和 Markdown 教学说明 |
| `difficulty`、`tags`、`taskType` | 教师界面的难度、标签和任务类型 |
| `omitNodes` | 从学生模板移除的答案节点 ID。生成器为缺失节点、相关连线及执行所需的字段生成步骤 |
| `clearFields` | 清空并安排学生填写的字段，如 `{"nodeId":"end","fieldPath":"data.outputs"}`。可用 `exact` 覆盖该字段的默认校验方式 |
| `guides` | 可选，按步骤 ID 替换指导文字。步骤 ID 见下方 |
| `testCases` | 建议测试用例，每项为 `{"question":{"输入变量名":"示例值"},"hint":"预期输出说明"}` |

生成器使用答案中的稳定 ID，按添加节点、连线、配置字段的顺序编排步骤。步骤 ID 分别为 `add-节点ID`、`connect-连线ID`、`configure-节点ID-字段名`，字段名省略 `data.` 前缀。模板变量映射和结束节点输出默认要求与参考配置一致。模板文本、模型和提示词默认只要求已配置，开放式答案用样例验证输出。

当前支持 `workflow` 模式的线性图，包含开始、模板转换、LLM、结束节点。保留开始节点和输入声明。LLM 运行需要平台可用模型，从零添加使用上下文的 LLM、分支、循环、迭代、工具和知识库等场景需要教师手工配置。参考图及教学配方使用不含密钥的资料。

教师端「AI 生成」使用同一生成器。模型只编写工作流和配方，模板和步骤仍由脚本生成，再经过平台任务配置校验。[教师端生成规则](../../../agent-training-backend/agent-training-service/service-task/src/main/resources/task-ai/generate.md)和[输入示例](../../../agent-training-backend/agent-training-service/service-task/src/main/resources/task-ai/example-plan.json)也可用于本地编写配方。

教师打开「创建任务」可直接使用会议纪要示例。它由 [会议纪要 DSL](../../../scripts/runtime/fixtures/training-task/meeting-notes.yml) 和 [教学配方](../../../scripts/runtime/fixtures/training-task/meeting-notes.recipe.json) 生成。开始节点已声明三个输入，学生添加模板转换节点、连线、映射变量、编写模板，并给结束节点配置 `minutes` 输出。
