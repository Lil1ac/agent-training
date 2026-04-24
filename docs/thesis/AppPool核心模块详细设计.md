# 第5章 App Pool 应用池核心模块详细设计

> 本文档为毕业论文第5章"核心模块详细设计与实现"中 **5.1 App Pool 应用池** 的完整草稿
> 可直接整合进论文，或按学校格式要求调整

---

## 5.1 App Pool 应用池设计与实现

### 5.1.1 问题背景

在 AI 教学实训场景中，如果采用每位学生固定绑定一个 Dify 工作流应用实例（App）的方案，存在以下问题：

| 问题 | 描述 | 影响 |
|------|------|------|
| **资源利用率低** | 学生大部分时间处于编辑/浏览状态，App 实例长期闲置却不可复用 | 计算资源浪费 |
| **扩展成本高** | 新增学生即意味着新增 Dify App，管理和维护成本线性增长 | 运维复杂度O(n) |
| **并发瓶颈** | 课堂场景下全班 30-50 人同时运行，Dify 端面临密集的并发请求 | 体验下降甚至服务不可用 |

**表 5-1 固定绑定方案问题分析**

为解决这些问题，本系统引入了 **App 池（Application Pool）** 机制：将 Dify App 作为可复用的共享资源，运行时按需从池中分配，执行完毕立即释放回池，实现"虚拟多租户"的资源共享模型。

### 5.1.2 池化架构设计

App 池以 PostgreSQL 表 `workflow_app_pool` 为存储载体，每行代表一个 Dify App 槽位，支持两种应用模式：

```sql
CREATE TABLE workflow_app_pool (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    app_id           VARCHAR(255) NOT NULL,        -- Dify App ID
    app_mode         VARCHAR(50) NOT NULL DEFAULT 'workflow',  -- workflow | advanced-chat
    status           VARCHAR(20) NOT NULL DEFAULT 'idle',      -- idle | busy
    locked_at        TIMESTAMPTZ,                  -- 分配时间
    locked_by_user_id UUID,                        -- 占用者
    created_at       TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP,
    deleted          INTEGER DEFAULT 0               -- 逻辑删除
);
```

**表 5-2 App 池数据模型**

| app_mode | 说明 | 典型场景 |
|----------|------|----------|
| `workflow` | 普通工作流（ DAG 编排） | 自由实验、标准演练的 DAG 编排执行 |
| `advanced-chat` | 聊天工作流（多轮对话） | 多轮对话、语音交互（TTS/STT） |

通过 `app_mode` 字段区分槽位类型：
- **`workflow`**：用于普通工作流执行
- **`advanced-chat`**：用于支持语音功能的复杂对话场景

### 5.1.3 原子分配：SELECT FOR UPDATE SKIP LOCKED

在并发场景下，多个学生可能同时请求分配 App 槽位。传统方案使用 `SELECT ... FOR UPDATE` 锁定选中行，但高并发下会产生串行等待。

本系统采用 PostgreSQL 的 `FOR UPDATE SKIP LOCKED` 实现**无等待的行级锁**：

```sql
UPDATE workflow_app_pool p
SET status = 'busy',
    locked_at = NOW(),
    locked_by_user_id = #{lockedByUserId},
    updated_at = NOW()
WHERE p.id = (
    SELECT id
    FROM workflow_app_pool
    WHERE status = 'idle' AND deleted = 0 AND app_mode = #{appMode}
    ORDER BY id
    LIMIT 1
    FOR UPDATE SKIP LOCKED
)
RETURNING p.app_id
```

**表 5-3 原子分配 SQL 语义**

| 子句 | 作用 |
|------|------|
| `FOR UPDATE` | 对选中行加排他锁，阻止其他事务同时修改 |
| `SKIP LOCKED` | 若目标行已被其他事务锁定，则**跳过**该行而非等待 |
| `RETURNING` | 直接返回分配的 `app_id`，减少一次 DB 往返 |

**优化效果：**

| 指标      | 优化前（两段式）                      | 优化后（原子SQL） | 提升    |
| ------- | ----------------------------- | ---------- | ----- |
| DB 往返次数 | 2次（SELECT + UPDATE）           | 1次         | 50%   |
| 行锁持有时间  | SELECT获取锁 → Java处理 → UPDATE释放 | 单条SQL内完成   | 数量级提升 |
| 事务粒度    | 较粗（跨Java代码）                   | 极细（DB端）    | -     |

### 5.1.4 运行互斥：Redis 分布式锁

App 分配成功并不足以保证并发安全——同一用户可能在短时间内重复点击"运行"，导致多个 SSE 连接同时建立。本系统通过 **Redis 分布式锁** + **运行登记表** 双重机制保证同一用户同一时间只运行一个工作流：

**WorkflowRunLockManager（Redis SETNX）：**

```java
public boolean tryAcquire(UUID userId) {
    String key = "agent-training:workflow:run:" + userId;
    return Boolean.TRUE.equals(
        redisTemplate.opsForValue().setIfAbsent(key, "1", 10, TimeUnit.SECONDS)
    );
}

public void release(UUID userId, String token) {
    String key = "agent-training:workflow:run:" + userId;
    redisTemplate.delete(key);
}
```

**RunningWorkflowRegistry（Redis Hash）：**

```java
// Redis Key: "agent-training:running-workflows"
// Hash Field: userId → JSON(RunningWorkflowEntry)

public void register(UUID userId, UUID taskId, String difyApiKey) {
    RunningWorkflowEntry e = new RunningWorkflowEntry();
    e.setUserId(userId);
    e.setTaskId(taskId);
    e.setStartTimeMs(System.currentTimeMillis());
    stringRedisTemplate.opsForHash().put(KEY, userId.toString(),
        objectMapper.writeValueAsString(e));
}
```

**表 5-4 运行态双保险机制**

| 机制 | 存储 | 作用 | TTL |
|------|------|------|-----|
| 运行互斥锁 | Redis String (SETNX) | 保证同一用户不并发运行 | 10秒（自动兜底） |
| 运行登记表 | Redis Hash | 跨进程可见，供超时调度器扫描 | 无（显式删除） |

### 5.1.5 三源一致性：PostgreSQL + Redis Lock + Registry

系统存在三个运行状态数据源：

**表 5-5 三源一致性分析**

| 数据源                            | 作用                   | 不一致诱因           |
| ------------------------------ | -------------------- | --------------- |
| PostgreSQL `workflow_app_pool` | 槽位 idle/busy 真相      | 进程崩溃未执行 release |
| Redis **运行互斥锁**                | 用户级并发互斥              | 锁 TTL 与执行时长不匹配  |
| Redis **运行登记表**                | 谁在跑、taskId、startTime | 与 DB 更新顺序竞态     |

**不一致场景分析：**

1. **进程崩溃**：分配后未执行 release，PostgreSQL 保持 busy，但 Redis 锁/登记可能已失效
2. **网络分区**：Redis 操作成功但 PostgreSQL 回滚
3. **强制释放**：管理员强制归还槽位，但用户侧 Redis 状态未清理

**补偿手段——僵死回收（reclaimStaleSlots）：**

```java
@Scheduled(fixedDelayString = "#{@workflowAppPoolProperties.reclaimInterval.toMillis()}")
@Transactional(rollbackFor = Exception.class)
public void reclaimStaleSlots() {
    OffsetDateTime staleThreshold = OffsetDateTime.now()
        .minus(poolProperties.getMaxLeaseDuration()); // 默认1分钟
    for (String mode : new String[]{"workflow", "advanced-chat"}) {
        // 1. 查询即将回收的占用者
        List<UUID> staleOccupants =
            workflowAppPoolMapper.listStaleBusyOccupantUserIds(mode, staleThreshold);
        // 2. 回收僵死槽位
        int n = workflowAppPoolMapper.reclaimStaleBusySlots(mode, staleThreshold);
        if (n > 0) {
            // 3. 同步清理 Redis 侧运行态
            reconcileRunningStateForUsers(staleOccupants);
            log.info("定时回收僵死槽位 app_mode={} reclaimed={}", mode, n);
        }
    }
}
```

```java
private void reconcileRunningStateForUsers(List<UUID> occupantUserIds) {
    for (UUID userId : occupantUserIds) {
        // 清除 Redis 运行登记
        runningWorkflowRegistry.unregister(userId);
        // 清除 Redis 运行互斥锁
        workflowRunLockManager.forceClearRunLockForUser(userId);
    }
}
```

**分配前回收（Reclaim-on-Allocate）：**

```java
private String doAllocate(UUID lockedByUserId, String mode) {
    while (attempts < maxAttempts) {
        String appId = tryAllocateOne(lockedByUserId, mode);
        if (appId == null && poolProperties.isReclaimOnAllocate()) {
            // 池耗尽时先尝试回收僵死，再重试分配
            List<UUID> staleOccupants = ...;
            int reclaimed = workflowAppPoolMapper.reclaimStaleBusySlots(mode, staleThreshold);
            if (reclaimed > 0) {
                reconcileRunningStateForUsers(staleOccupants);
                appId = tryAllocateOne(lockedByUserId, mode);
            }
        }
        if (appId != null) return appId;
    }
    // 无空闲且无法回收，入队等待
    throw new BusinessException(PoolErrorCodes.APP_POOL_QUEUED, "执行环境繁忙，已进入队列");
}
```

### 5.1.6 异常回收与超时归还

双重僵死回收策略确保槽位不会因异常而永久泄漏：

**策略一：定时回收（Scheduled Reclaim）**

- 执行频率：每 1 分钟（`reclaimInterval`）
- 触发条件：`locked_at` 早于 `now() - maxLeaseDuration`（默认 1 分钟）
- 覆盖场景：进程崩溃、网络中断、浏览器关闭

**策略二：分配前回收（Reclaim-on-Allocate）**

- 时机：每次 `allocate` 发现池耗尽时
- 优点：零等待，主动清理
- 副作用：分配耗时略有增加，但提升整体吞吐量

### 5.1.7 池耗尽排队与 SSE 通知

当池耗尽且无法回收时，传统方案直接报错，用户体验差。本系统实现**排队机制**：

**Redis List 队列：**

```java
// 入队
public int enqueue(String appMode, UUID userId, Duration timeout) {
    String queueKey = "agent-training:pool:queue:" + appMode;
    long expireAt = System.currentTimeMillis() + timeout.toMillis();
    redisTemplate.opsForList().leftPush(queueKey, userId.toString());
    redisTemplate.expire(queueKey, timeout);
    return getPosition(userId); // 返回排队位置
}

// 出队通知
public UUID pollNextValidUser(String appMode) {
    String queueKey = "agent-training:pool:queue:" + appMode;
    return redisTemplate.opsForList().rightPop(queueKey);
}
```

**SSE 实时通知：**

```java
// Spring SSE
@GetMapping("/queue/subscribe")
public SseEmitter subscribe(@RequestParam UUID userId) {
    SseEmitter emitter = new SseEmitter(Long.MAX_VALUE);
    notifyService.register(userId, emitter);
    emitter.onCompletion(() -> notifyService.remove(userId));
    return emitter;
}

// 有槽位释放时
public void notifySlotAvailable(UUID userId, String appMode) {
    SseEmitter emitter = getEmitter(userId);
    if (emitter != null) {
        emitter.send(SseEmitter.event()
            .name("slot_available")
            .data(Map.of("appMode", appMode)));
    }
}
```

**前端指数退避重试：**

```typescript
const delays = [3000, 6000, 12000];  // 3s, 6s, 12s

async function runWithPoolRetry(action, contextText) {
  let attempt = 0;
  while (true) {
    try {
      await action();
      return;
    } catch (error) {
      if (!isPoolUnavailableError(error) || attempt >= delays.length)
        throw error;
      ElMessage.warning(`${contextText}执行环境繁忙，` +
        `${delays[attempt] / 1000}秒后自动重试...`);
      await sleep(delays[attempt++]);
    }
  }
}
```

### 5.1.8 可观测性：Micrometer 指标体系

App 池通过 Micrometer 暴露 Prometheus 兼容指标：

**表 5-6 App Pool 核心指标**

| 指标名 | 类型 | 标签 | 说明 |
|--------|------|------|------|
| `workflow.app.pool.size` | Gauge | app_mode, status | 各类型 idle/busy 数量 |
| `workflow.app.pool.allocate.duration` | Timer | app_mode | 分配耗时 |
| `workflow.app.pool.allocate.total` | Counter | app_mode, result | 分配成功/失败次数 |
| `workflow.app.pool.reclaim.total` | Counter | app_mode | 回收次数 |
| `workflow.app.pool.force_release.total` | Counter | app_mode, result | 强制释放次数 |
| `workflow.app.pool.queue.size` | Gauge | app_mode | 排队人数 |

**指标预注册（避免热路径 GC 压力）：**

```java
@PostConstruct
private void preRegisterMeters() {
    for (String mode : new String[]{"workflow", "advanced-chat"}) {
        allocateTimersByMode.put(mode,
            meterRegistry.timer(METRIC_POOL + ".allocate.duration", TAG_APP_MODE, mode));
        allocateSuccessCountersByMode.put(mode,
            meterRegistry.counter(METRIC_POOL + ".allocate.total", TAG_APP_MODE, mode, TAG_RESULT, "success"));
        // ...
    }
}
```

### 5.1.9 安全性：释放归属校验

为防止恶意释放他人占用的槽位，`release` 接口增加归属校验：

```java
@Override
@Transactional(rollbackFor = Exception.class)
public void release(String appId, UUID lockedByUserId) {
    // SQL 中增加 WHERE locked_by_user_id = #{lockedByUserId}
    int released = workflowAppPoolMapper.releaseOwned(appId, lockedByUserId);
    if (released > 0) {
        incrementIdleDecrementBusy(mode);
        notifyQueuedUsers(mode, 1);
    }
}
```

```sql
UPDATE workflow_app_pool
SET status = 'idle', locked_at = NULL, locked_by_user_id = NULL
WHERE app_id = #{appId} AND deleted = 0
  AND locked_by_user_id = #{lockedByUserId}  -- 归属校验
```

**表 5-7 安全性对比**

| 维度 | 优化前 | 优化后 |
|------|--------|--------|
| 释放校验 | 无，任意调用方可释放 | 仅占用者本人可释放 |
| 前端退避 | 通用错误文案 | 语义化错误 + 自动重试 |
| 错误码统一 | 分散 | `PoolErrorCodes` 集中映射 |

### 5.1.10 完整执行流程时序图

```mermaid
sequenceDiagram
    participant FE as 前端Vue
    participant GW as Gateway
    participant Lab as service-lab
    participant Pool as App Pool
    participant Redis as Redis
    participant PG as PostgreSQL
    participant Dify as Dify Console

    Note over FE,Dify: 正常执行路径

    FE->>GW: POST /student-workflow/run/stream
    GW->>Lab: route
    Lab->>Redis: tryAcquire(userId)  ★互斥锁
    alt 锁获取失败
        Lab-->>FE: 409 Conflict (已在运行)
    end
    Lab->>PG: allocateOneReturning()  ★原子分配
    PG-->>Lab: appId
    Lab->>Redis: register(userId, taskId)  ★运行登记
    Lab->>Dify: syncDraft(appId, graph)
    Lab->>Dify: runWorkflowSSE(appId)
    Dify-->>Lab: SSE 事件流
    Lab-->>FE: SSE Stream
    Note over Lab: 执行完成（doFinally）
    Lab->>PG: releaseOwned(appId, userId)  ★归属校验释放
    PG-->>Lab: OK
    Lab->>Redis: unregister(userId)
    Lab->>Redis: release(userId)
    Lab->>Pool: notifyQueuedUsers()  ★通知排队者

    Note over FE,Dify: 僵死回收路径（定时调度）

    Lab->>PG: listStaleBusyOccupantUserIds()
    Lab->>PG: reclaimStaleBusySlots()
    Lab->>Redis: reconcileRunningState()  ★三源对齐
```

### 5.1.11 小结

App Pool 应用池通过以下核心机制，在 Console API + Sync-Before-Run 方案（每学生独占 App）的设计基础上，解决了固定绑定带来的资源浪费和并发瓶颈问题：

1. **PostgreSQL `FOR UPDATE SKIP LOCKED`**：实现无等待的行级锁，单条 SQL 完成原子分配
2. **Redis 双保险**：运行互斥锁 + 运行登记表，保证同一用户不并发运行
3. **三源一致性补偿**：定时回收 + 分配前回收 + 强制释放，同步清理 PostgreSQL 和 Redis 状态
4. **排队通知机制**：池耗尽时入队等待，SSE 实时通知，实现零失败体验
5. **Micrometer 可观测性**：Prometheus/Grafana 监控覆盖分配、回收、排队全链路

该模块作为本系统的**核心创新点**，已支撑教学高峰场景下的稳定运行，详见第 6 章系统测试结果。
