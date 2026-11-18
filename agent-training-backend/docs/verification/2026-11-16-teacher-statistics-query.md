# 教师执行统计查询对照

教师总览只展示运行次数和终态分布，单任务及批量任务统计还展示平均时长。原统计 SQL 同时从每条轨迹的 `parsed_logs` 提取 Token 数。历史数据量上升时，教师页为未使用的字段访问了大量宽日志。现在教师统计走普通列聚合，Dashboard 的平均 Token 数仍由原查询计算。 [统计查询实现](../../agent-training-service/service-execution/src/main/java/com/agent/training/execution/mapper/ExecutionTraceStatsMapper.java)

## 测量条件

- 使用本机独立 PostgreSQL 15.15。按 Execution 的 `schema.sql` 创建表和索引，写入 20,000 条合成轨迹，覆盖 32 个任务、4 种状态、逻辑删除和跨日数据。有效轨迹 18,182 条，日志每条平均 8,284 字节。
- 当前工作区对照 Git 基线 `9335bad`，同库、同表、同数据。关闭 JIT 和并行查询，先核对两版结果中所有展示字段双向 `EXCEPT ALL` 为零，再按旧、新、新、旧交替测试五轮，每个版本采样十次。
- 使用 `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` 的 `Execution Time` 及根节点 `Shared Hit Blocks + Shared Read Blocks`。统计包含数据库执行时间和共享缓冲区访问，HTTP、Feign 和页面渲染在测量范围之外。

| 查询 | 执行耗时中位数，旧 → 新 | 共享缓冲区访问块数中位数，旧 → 新 |
| --- | ---: | ---: |
| 教师总览全局聚合 | 75.38 → 3.39 ms | 73,056 → 328 |
| 教师任务聚合，筛选 16 个任务 | 32.38 → 2.70 ms | 36,827 → 463 |

## 复测方法

使用空的测试库执行 Execution schema，再生成宽日志。随机性由确定性的散列提供，可以复用同一批数据。

```sql
INSERT INTO execution_trace (task_id, status, duration_ms, created_at, deleted, parsed_logs)
SELECT md5('task-' || (n % 32))::uuid,
       (ARRAY['SUCCEEDED', 'FAILED', 'STOPPED', 'RUNNING'])[((n / 32) % 4) + 1],
       100 + (n % 1200), CURRENT_TIMESTAMP - make_interval(secs => n * 60),
       CASE WHEN n % 11 = 0 THEN 1 ELSE 0 END,
       jsonb_build_object('summary', jsonb_build_object('total_tokens', n % 1200),
                          'steps', jsonb_build_array(jsonb_build_object('outputs', payload.body)))
FROM generate_series(1, 20000) n
CROSS JOIN LATERAL (
    SELECT string_agg(md5(n || ':' || part), '' ORDER BY part) AS body
    FROM generate_series(1, 256) part
) payload;
ANALYZE execution_trace;
SET jit = off;
SET max_parallel_workers_per_gather = 0;
```

全局对比两版 `aggregateGlobal`。任务聚合对比基线的 `aggregateByTaskIds` 和当前的 `summarizeByTaskIds`，两条 SQL 中的 `#{taskIds}` 统一替换为 `ARRAY(SELECT md5('task-' || n)::uuid FROM generate_series(0, 15) n)`。现有 PostgreSQL 回归另行验证教师统计会忽略历史日志的 Token 格式，同时保留 Dashboard 的平均 Token 数。 [统计回归](../../agent-training-service/service-execution/src/test/java/com/agent/training/execution/service/impl/ExecutionTracePostgresTest.java)
