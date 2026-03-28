# App 池模块 — 分解说明与论文表述（配合长文笔记）

#Agent实训 #App池 #毕业论文

> 若你已在 Obsidian 中维护 [[app-pool-design-and-optimization]] **全文**（含数据模型、SKIP LOCKED、第九节三源与 Mermaid），本文 **不重复** 大段 SQL，只做 **模块分解、职责边界、论文目录映射**，便于毕设「分小节」抄写与答辩。

## 1. 模块在系统中的职责

| 子职责 | 说明 | 论文小节建议标题 |
|--------|------|------------------|
| 槽位数据模型 | `workflow_app_pool` 表，`app_mode` 区分 workflow / advanced-chat | 数据结构设计 |
| 并发分配 | 单条 `UPDATE … RETURNING` + `SKIP LOCKED` | 高并发下的资源分配 |
| 排队与通知 | 池满入队、Redis List + SSE 通知（实现以代码为准） | 队列与用户体验 |
| 僵死回收 | 超时 busy 槽位置回 idle、`listStaleBusyOccupantUserIds` | 异常与容错 |
| 三源 reconcile | 回收/强释后对 Redis **运行登记** 与 **运行互斥锁** 同步清理 | 一致性与分布式状态 |
| 审计 | `PoolAuditEvent` → 监听器落库 | 安全与运维审计 |
| 错误契约 | `PoolErrorCodes` 与 `ApiResponse.error` 嵌套字段 | 接口与前后端对齐 |

## 2. 与其他模块的接口关系

```mermaid
flowchart LR
  subgraph lab [service_lab]
    PoolSvc[WorkflowAppPoolService]
    Lock[WorkflowRunLockManager]
    Reg[RunningWorkflowRegistry]
    Sync[ConsoleDraftSyncService]
    Speech[LabSpeechService]
  end
  subgraph storage [PostgreSQL_Redis]
    PG[(workflow_app_pool)]
    Redis[(run_lock_and_registry)]
  end
  PoolSvc --> PG
  PoolSvc --> Redis
  Sync --> PoolSvc
  Speech --> PoolSvc
  Lock --> Redis
  Reg --> Redis
```

## 3. 关键代码锚点（写论文时脚注用）

- `WorkflowAppPoolServiceImpl`：分配、释放、排队、回收、强释、指标、事件发布。
- `WorkflowAppPoolMapper.xml`：`allocateOneReturning`、`reclaimStaleBusySlots`、`listStaleBusyOccupantUserIds`。
- `WorkflowRunLockManager`：Token + Lua 释放、运维 `forceClearRunLockForUser`。
- `RunningWorkflowRegistryImpl`：运行中登记（Redis Hash）。
- `PoolAuditEvent` / `PoolAuditEventListener`：审计落库。

## 4. 论文中可强调的「设计决策」话术（示例）

- **为何池化**：课堂峰值下「一人一 App」成本与 Dify 侧实例数不可接受，池化实现 **多用户分时复用同一 Dify App**，由平台保证 **互斥租约** 与 **草稿同步**。
- **为何 PostgreSQL + SKIP LOCKED**：在应用层无分布式锁的前提下，用数据库行锁实现 **可串行化竞争同一 idle 行** 的公平性与正确性；`SKIP LOCKED` 避免长事务阻塞。
- **为何还要 Redis**：多实例 lab 下 **运行态** 与 **互斥** 需跨进程可见；DB 反映槽位占用，Redis 反映「谁在跑」与「锁」，二者通过 **回收/强释路径 reconcile** 对齐。

## 5. 与观测、运维文档的关系

- 指标含义与 PromQL：[[运维观测/app-pool-observability]]
- 日常操作与阈值：[[运维观测/app-pool-ops-sop]]

## 相关笔记

- [[app-pool-design-and-optimization]]
- [[工作流DSL与Dify同步]]
- [[speech-tts-stt-implementation]]
- [[00-MOC-项目文档总览]]
