# M06：service-task（任务仓库与教学定义）

#Agent实训 #模块详解

---

## 一、设计背景

「Agent 实训」的 **课程单元** 是 **任务（Task）**：教师绑定 Dify 应用、下发 **底图**、配置 **准入节点** 与 **图编辑策略**，并在标准模式下配置 **Step Protocol**。若任务与执行混在同一服务，会导致：

1. **发布节奏不同**：任务配置变更频繁，执行高峰独立扩容困难。
2. **权限模型混乱**：教师编辑任务与学生运行工作流的安全边界不清。

**`service-task`**（端口 **8081**）作为 **任务定义的权威服务**，经网关 **`/api/task/**`** 对外；**学生进度与工作流实例** 在 **service-lab**（见 [[M07-lab-standard-标准演练]]、[[M08-lab-workflow-学生工作流与自由实验]]）。

**仓库路径**：`agent-training-backend/agent-training-service/service-task/`

---

## 二、核心概念分层

| 概念 | 存储归属 | 说明 |
|------|----------|------|
| 任务元数据 | task 服务 DB | 标题、描述、关联 Dify app、任务级 API Key 等 |
| 底图 `graph_data` | 任务表 jsonb | 老师预设完整 Dify DSL，作模板基线 |
| `allowed_nodes` | 任务表 jsonb | 学生允许使用的节点类型白名单 |
| `graph_config` | 任务表 jsonb | 节点级/类型级/全局编辑权限（见教学网关文档） |
| `standard_step_protocol` | 任务表 jsonb | **标准演练步骤协议**（步骤、policy、validators） |
| 学生标准进度 + 学生图 | **lab 库** | `current_step_index`、`completed_steps`、`graph_data` 等，与任务表 **外键关联** 但不同表 |

**原则**：协议与底图是 **任务定义**；学生画布是 **运行态副本**，随教学推进演进。

---

## 三、Step Protocol 结构（论文可配图）

协议为 JSON，典型包含：

- `mode`: `STANDARD`
- `version`: 协议版本，便于后端兼容旧进度
- `steps[]`: 每步含 `stepId`、`index`、`title`、`guide`
  - **`policy`**：前端画布交互约束（允许增删节点类型、连线规则、`editableFields` 等）
  - **`validators`**：后端可执行规则（如 `NODE_COUNT`、`min`/`max`、`message`）

示例片段（与仓库 `standard-training.md` 一致）：

```json
{
  "stepId": "S1_ADD_START",
  "index": 0,
  "policy": {
    "allowAddNodeTypes": ["start"],
    "allowConnect": [{ "fromType": "start", "toType": "llm" }]
  },
  "validators": [
    { "type": "NODE_COUNT", "nodeType": "start", "min": 1, "max": 1 }
  ]
}
```

**论文点**：「政策前端 enforcement + 校验后端 authoritative」——防止绕过前端直接调 API。

---

## 四、教学网关与 WorkflowAdapter（边界说明）

仓库 `teaching-gateway.md` 描述 **底图 + 学生差异** 的合并与校验（**WorkflowAdapter**）。需明确：

- **学生工作流保存主路径** 已采用 **全量透传**，后端不 merge DSL（见 [[M08-lab-workflow-学生工作流与自由实验]]）。
- Adapter 仍适用于 **教学校验**、历史兼容或需「模板 + 差异」的场景。

论文应用一节 **「适用边界」** 避免审稿人认为架构自相矛盾。

---

## 五、与 service-lab 的协作

```mermaid
sequenceDiagram
  participant FE as Frontend
  participant GW as Gateway
  participant Task as service_task
  participant Lab as service_lab
  FE->>GW: GET task detail / manage APIs
  GW->>Task: /api/task/**
  FE->>GW: standard view / save graph
  GW->>Lab: /api/standard-training/**
  Lab->>Task: Feign 拉任务+协议+底图
  Lab-->>FE: StandardTrainingViewDTO
```

---

## 六、任务级 Dify API Key

工作流运行使用 **任务存储的发布态 Key**（`difyApiKey`），而非全局单一 Key，实现：

- 多课堂、多任务密钥隔离。
- 与 [[M03-infrastructure-Dify双通道SDK]] 中「知识库全局 Key」区分。

---

## 七、管理端与前端入口

- 教师 **任务管理** 路由：`/workspace/task-manage`（[[M13-web-前端工程]]）。
- 任务保存后，学生端 **模式选择** 再进入标准/自由实验。

---

## 八、数据一致性与版本升级

- **`protocol_version`**：任务协议升级时，可策略性 **重置** 或 **迁移** 学生进度（需产品决策，论文可写「预留字段」）。
- 删除任务：需考虑 **级联** 学生进度与执行记录（软删 vs 硬删，以仓库实现为准）。

---

## 九、测试要点

| 用例 | 期望 |
|------|------|
| 新建任务 + 配置协议 | DB 中 jsonb 可反序列化为约定结构 |
| lab 拉 view | 含完整 steps 与当前 progress |
| 非法 step 完成 | 后端拒绝推进 |

---

## 十、与论文章节对应

- **数据库设计**：任务表字段 + ER 与 lab 表关系。
- **教学系统设计**：Step Protocol 作为「数字化教案」。

---

## 十一、仓库延伸阅读

- `agent-training-backend/docs/architecture/teaching-gateway.md`
- `agent-training-backend/docs/architecture/standard-training.md`（数据模型 §2、协议 §3）
- `TaskController`、`TaskManageController` 等（包路径以仓库为准）
- 教学侧「用 AI 写步骤/模板设计说明」：[docs/guides/标准演练任务设计-AI提示词参考.md](../../guides/标准演练任务设计-AI提示词参考.md)；课程层级示例：[docs/guides/课程任务层级设计-L1参考.md](../../guides/课程任务层级设计-L1参考.md)（非工程规范，仅供参考）
- 教学侧辅助（非工程契约）：[`docs/guides/标准演练任务设计-AI提示词参考.md`](../../../guides/标准演练任务设计-AI提示词参考.md)、[`docs/guides/课程任务层级设计-L1参考.md`](../../../guides/课程任务层级设计-L1参考.md)

---

## 十二、任务生命周期（状态机叙述）

| 阶段 | 说明 |
|------|------|
| 草稿 | 教师编辑中，未对学生可见 |
| 发布 | 学生可选做；关联池模式与 Dify 应用就绪 |
| 归档 | 学期结束只读 |

（若仓库无显式状态机，本节改为「产品语义」叙述，与实现标注「规划中」。）

---

## 十三、JSONB 字段的 Schema 演进

`graph_config`、`standard_step_protocol` 随产品迭代 **频繁变更**。建议论文写：

1. **协议 `version`** 字段；
2. 后端 **向后兼容** 解析（未知 validator 类型跳过或默认通过）；
3. 重大变更时 **数据迁移脚本**（SQL 放 `agent-training-backend/docs/sql/`）。

---

## 十四、与 Dify 应用生命周期的绑定

创建任务时常伴随 **Dify 侧创建 App**（经 [[M12-dify-admin-Dify管理面]]），任务表存 **`difyAppId` / API Key**。删除任务时需考虑 **池内槽位** 是否仍引用该 App（见 [[M09-lab-pool-应用池与并发/设计与优化-长文]] 运维节）。

---

## 十五、性能：任务列表分页

任务管理页数据量大时，**分页 + 索引**（`created_at`、`teacher_id`）应在论文「非功能需求」提及。

---

## 十六、测试用例补充

| 用例 | 期望 |
|------|------|
| 协议 JSON 非法 | 保存失败或明确错误码 |
| 超大底图 | jsonb 与 HTTP body 限制 |
| 学生拉 view | 不返回教师专用字段（若有） |
