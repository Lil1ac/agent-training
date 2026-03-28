# M11：service-execution（执行轨迹与统计）

#Agent实训 #模块详解

---

## 一、设计背景

实训平台每次工作流运行都会产生 **输入、输出、节点级事件、耗时、成功/失败** 等数据。若仅依赖 Dify 控制台历史：

1. **数据不在校方主权范围内**，难以做 **成绩分析、学习行为研究**。
2. **与教学系统用户 id、任务 id** 割裂，无法做 **按班统计**。

**`service-execution`**（端口 **8083**）将运行结果 **结构化持久化** 到自建库，并对外提供 **列表、详情、统计** API，经网关 **`/api/executions/**`**、**`/api/execution-trace/**`**。

**仓库路径**：`agent-training-backend/agent-training-service/service-execution/`

---

## 二、核心实体：execution_trace

### 2.1 语义

一条 trace 表示 **一次** 工作流执行（或一次被系统视为原子执行单元的运行）。用于：

- 学生 **执行记录** 页时间线。
- 教师 **执行管理**、**统计图表**。
- 与标准演练 **回溯/快照** 等高级功能的前端数据源（若产品启用）。

### 2.2 关键字段（论文 ER 可用）

| 字段语义 | 说明 |
|----------|------|
| userId / taskId | 谁、在哪个任务上跑 |
| status | 成功、失败、停止等 |
| durationMs | 总耗时 |
| executionMode | **区分 STANDARD / EXPERIMENT** 等 |
| inputs / outputs / parsedLogs | JSON/jsonb，含 token 统计等 |
| 关联 id | STANDARD → `standard_state_id`；EXPERIMENT → `workflow_id`（见 `standard-training.md` 数据模型） |

**具体列名以仓库 Entity 为准**。

---

## 三、与 service-lab 的分工

| 模块 | 职责 |
|------|------|
| **service-lab** | 编排 Dify 运行、池、锁、SSE 推送 |
| **service-execution** | **事实记录**与 **查询聚合**，不直接调 Dify（除非个别补偿逻辑，以代码为准） |

```mermaid
sequenceDiagram
  participant Lab as service_lab
  participant Ex as service_execution
  participant DB as PostgreSQL
  Lab->>Ex: Feign 创建/更新 trace
  Ex->>DB: persist
  participant FE as Frontend
  FE->>Ex: GET traces / stats
  Ex-->>FE: DTO + 图表数据
```

---

## 四、统计类 API（叙述级）

常见能力（路径以前端 `api` 封装与 Controller 为准）：

- **按用户 Dashboard**：个人总次数、成功率、耗时分布。
- **按任务 stats**：教师端某任务的聚合指标。
- **列表分页**：筛选 userId、taskId、时间范围、status。

论文可列 **「接口清单表」** 作为附录，截图 Grafana 或页面 KPI 作为 **实验结果**。

---

## 五、与前端页面对应

| 页面 | 路由（约） | 说明 |
|------|------------|------|
| 学生执行记录 | `/learning/execution-trace` | `ExecutionTrace.vue` |
| 我的统计 | `/learning/my-statistics` | 调用 dashboard 类 API |
| 教师统计 | `/workspace/statistics` | 任务维度聚合 |
| 执行管理 | `/workspace/execution-manage` | 管理视角列表 |

详见 [[M13-web-前端工程]]。

---

## 六、性能与存储

| 话题 | 建议写法 |
|------|----------|
| 数据量 | jsonb 较大时需 **分区表/归档** 策略（论文可写展望） |
| 索引 | taskId + createdAt、userId + createdAt 组合索引 |
| 读多写少 | 统计可走 **物化视图或定时汇总**（若已实现） |

---

## 七、隐私与合规

- trace 可能含 **学生输入内容**，论文中可提 **脱敏展示、保留期限、导出权限** 与教务政策一致。

---

## 八、测试建议

| 用例 | 期望 |
|------|------|
| 标准演练跑通 | 新增 trace，executionMode 正确，关联 standard_state |
| 自由实验跑通 | 关联 workflow_id |
| 统计接口 | 与明细 sum 一致（抽样核对） |

---

## 九、与论文章节对应

- **数据库设计**：trace 表 + 与 lab 表外键关系图。
- **系统实现**：Feign 写入与查询分离。

---

## 十、仓库锚点

- `ExecutionTraceController`
- `ExecutionController`
- `execution` 模块下 Entity/Mapper/Service

---

## 十一、延伸阅读

- `agent-training-backend/docs/architecture/standard-training.md`（§2.3 execution 关联）
- `agent-training-web` 中 `execution` 相关 `api/*.ts`

---

## 十二、写入路径与时序（论文序列图要点）

典型顺序：**工作流/演练服务完成一轮推理** → 聚合 chunk / 元数据 → **Feign 调用 execution 服务持久化**。论文可强调 **异步或同步写入** 对 **尾延迟** 的影响及当前选型理由。

---

## 十三、与前端 ExecutionTrace 页的契约

前端 **执行轨迹页**（如 `ExecutionTrace.vue`）依赖：**分页查询、详情展开、模式标识（标准/自由/语音等）**。接口字段变更需 **版本化或兼容旧前端**，避免答辩演示断链。

---

## 十四、统计口径说明（防答辩质疑）

| 指标 | 建议说明 |
|------|----------|
| 调用次数 | 是否含失败重试、是否去重 |
| 耗时 | 起止点（首 token / 流结束） |
| 用户数 | 登录用户 vs 匿名（若有） |

在论文 **「数据统计方法」** 中单列一小节可避免评委追问。

---

## 十五、论文可引用表述

> 执行轨迹将 **大模型实训过程** 从「黑盒对话」提升为 **可查询、可聚合的教学数据资产**，为过程性评价与实验复盘提供依据。
