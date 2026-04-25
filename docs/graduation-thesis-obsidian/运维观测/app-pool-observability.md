# App 池观测与告警配置 — 毕设模块详述

#Agent实训 #App池 #可观测性 #Prometheus #毕业论文

## 1. 模块定位

本笔记说明 **App 池** 在运行时可采集哪些 **Micrometer 指标**、如何在 **Prometheus/Grafana** 中查询、以及如何配置 **告警规则** 与 **教师端联动**。对应论文 **「系统测试与评估」「运维设计」「非功能需求—可观测性」**。

## 2. 设计目的

- **容量管理**：一眼看到各 `app_mode` 下 idle/busy 槽位与占用率，支撑扩容决策。
- **体验预警**：僵死槽位增多、分配失败率升高或池占用率长期过高时提前干预。
- **事后追溯**：结合审计与指标，复盘某次课堂高峰。

## 3. 指标总览与语义解释

当前系统暴露的核心指标（Prometheus 抓取后命名，`.` 变为 `_`）：

| Prometheus 风格名称 | 含义（论文可写） | 使用场景 |
|---------------------|------------------|----------|
| `workflow_app_pool_size{app_mode,status}` | 各模式下 idle/busy **槽位个数** | 容量面板、占用率 |
| `workflow_app_pool_exhausted_total{app_mode}` | 当前 **池耗尽/分配失败** 的累计次数 | 体验与容量预警 |
| `workflow_app_pool_stale_count{app_mode}` | 被判定为 **僵死** 的 busy 槽位计数 | 客户端异常断开、需回收 |
| `workflow_app_pool_allocate_total{app_mode,result}` | 分配结果计数（如 success、failure_exhausted） | 耗尽率、错误率 |
| `workflow_app_pool_allocate_duration_seconds` | 分配耗时分布 | P95/P99、性能回归 |
| `workflow_app_pool_reclaim_total` | 僵死回收次数 | 运维动作频率 |
| `workflow_app_pool_force_release_total` | 强制释放次数与结果 | 人工介入量 |

### Micrometer 与 Prometheus 名称对应

- Java 侧注册名多为 **`workflow.app.pool.*`**（与代码常量 `METRIC_POOL = "workflow.app.pool"` 一致）。
- Prometheus 暴露一般为 **`workflow_app_pool_*`**。写论文时建议 **统一用 Prometheus 名** 并脚注说明转换规则。

## 4. Grafana 面板建议（可直接进附录）

### 4.1 实时容量

- Busy：`sum(workflow_app_pool_size{status="busy"}) by (app_mode)`
- Idle：`sum(workflow_app_pool_size{status="idle"}) by (app_mode)`
- 占用率：  
  `sum(workflow_app_pool_size{status="busy"}) by (app_mode) / clamp_min(sum(workflow_app_pool_size) by (app_mode), 1)`

### 4.2 池耗尽与回收

- 池耗尽：`sum(rate(workflow_app_pool_exhausted_total[5m])) by (app_mode)`
- 僵死：`sum(workflow_app_pool_stale_count) by (app_mode)`
- 近 10 分钟回收增量：`increase(workflow_app_pool_reclaim_total[10m])`

### 4.3 分配健康度

- 耗尽失败速率：`sum(rate(workflow_app_pool_allocate_total{result="failure_exhausted"}[5m])) by (app_mode)`
- 成功速率：`sum(rate(workflow_app_pool_allocate_total{result="success"}[5m])) by (app_mode)`
- P95 分配耗时：  
  `histogram_quantile(0.95, sum(rate(workflow_app_pool_allocate_duration_seconds_bucket[5m])) by (le,app_mode))`

## 5. 告警规则示例（YAML）

```yaml
groups:
  - name: app-pool-alerts
    rules:
      - alert: AppPoolHighUtilization
        expr: |
          (
            sum(workflow_app_pool_size{status="busy"}) by (app_mode)
            /
            clamp_min(sum(workflow_app_pool_size) by (app_mode), 1)
          ) > 0.85
        for: 10m
        labels:
          severity: warning
        annotations:
          summary: "App池占用率过高 ({{ $labels.app_mode }})"
          description: "持续10分钟 >85%，建议扩容槽位或排查执行耗时。"

      - alert: AppPoolExhaustedFailuresHigh
        expr: |
          sum(rate(workflow_app_pool_allocate_total{result="failure_exhausted"}[5m])) by (app_mode) > 0.2
        for: 10m
        labels:
          severity: critical
        annotations:
          summary: "App池耗尽失败频繁 ({{ $labels.app_mode }})"
          description: "建议立即扩容或检查任务是否过长。"

      - alert: AppPoolQueueBacklog
        expr: sum(workflow_app_pool_queue_size) by (app_mode) > 20
        for: 5m
        labels:
          severity: warning
        annotations:
summary: "App池分配失败率升高 ({{ $labels.app_mode }})"
          description: "检查僵死槽位与强制释放记录。"
```

## 6. 与教师端/产品的联动建议

- 占用率 > 80%：界面提示「建议扩容」并给出大致槽位缺口（可按教学班级人数估算）。
- `failure_exhausted` 速率升高：提示「执行环境紧张」并引导管理员查看池监控页。
- 分配失败率持续增长：联动 [[运维观测/app-pool-ops-sop]] 中的僵死回收与强释流程。

## 相关笔记

- [[M09-lab-pool-应用池与并发/设计与优化-长文]]
- [[M09-lab-pool-应用池与并发/概览与论文要点]]
- [[运维观测/app-pool-ops-sop]]
- [[00-MOC-项目文档总览]]
