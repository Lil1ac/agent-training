# ADR-003: App Pool 使用 PostgreSQL SKIP LOCKED + Redis 锁的混合并发方案

**状态**: 已采纳
**日期**: 2025-12（首次实施），2026-02（补充排队与三源补偿）
**领域**: App Pool 与并发治理

## 背景

课堂场景下，30-50 个学生同时运行工作流。如果每个学生独占一个 Dify App，需要 30-50 个 App 实例，资源浪费严重。同时，Dify Console API 的 Sync-Before-Run 要求运行时有一个可用于同步草稿的 App。

## 决策

### App Pool 化
Dify App 作为可复用的槽位，多学生分时复用。运行时流程：
```
allocate(App) → sync draft → run → release(App)
```

### 分配：PostgreSQL `UPDATE … RETURNING` + `SKIP LOCKED`
- 单条 SQL 原子操作完成"查 idle → 标记 busy → 返回 appId"
- `SKIP LOCKED` 避免并发竞争时的事务阻塞
- 分配前先尝试回收僵死槽位（reclaim-on-allocate）

### 运行互斥：Redis 锁
- `WorkflowRunLockManager`：同一学生同一时间仅允许一个运行（用户级互斥）
- `RunningWorkflowRegistry`：运行中登记（记录谁在跑、跑哪个 task）
- 多实例 lab 下需跨进程可见，Redis 满足此要求

### 三源一致性：补偿机制
三个数据源（PostgreSQL 槽位 + Redis 运行登记 + Redis 运行锁）在进程崩溃时可能不一致。通过以下补偿：
- 定时僵死回收（reclaimStaleSlots）
- 分配前回收（reclaim-on-allocate）
- 强制释放后清理登记与锁

### 池耗尽：排队通知
池中无空闲槽位时，不再直接失败。用户进入 Redis 等待队列，槽位释放时通过 SSE 通知排队者。

## 理由

1. **PostgreSQL 是槽位权威数据源**: 槽位状态需要持久化且与审计日志一致。`SKIP LOCKED` 实现无锁竞争的高并发分配。
2. **Redis 是运行态数据源**: 运行态需要低延迟 + TTL 自动过期 + 跨实例可见。与 DB 的持久化需求不同，两者互补而非冗余。
3. **不选纯 DB 方案**: 行锁在 50 并发下压力大，且运行态信息（谁在跑、taskId）不需要持久化到表结构。
4. **不选纯 Redis 方案**: Redis 数据不持久，进程重启后槽位状态丢失，影响审计和运维。

## 后果

- 运维需同时关注 PostgreSQL 和 Redis 的状态对齐
- 僵死回收 TTL 设置需要平衡"快速回收"和"误杀正常长任务"
- 排队通知依赖 SSE 连接，前端需处理连接断开的 pending 补发
