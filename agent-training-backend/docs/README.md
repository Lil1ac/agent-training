# 后端文档

| 内容 | 文档 |
| --- | --- |
| 开发、构建与测试 | [开发手册](DEVELOPER_GUIDE.md)、[架构原则](architecture/ARCH_PRINCIPLES.md) |
| 平台工作流 v1 | [架构和分期](../../docs/adr/ADR-003-independent-workflow.md)、[节点字段](../../docs/adr/ADR-004-native-node-coverage.md)、[平台验收](../../docs/verification/workflow-platform.md) |
| 工作流执行 | [工作流保存与执行](architecture/workflow-architecture.md)、[标准演练](architecture/standard-training.md)、[前后端路由](architecture/lab-frontend-backend-map.md) |
| 运行可靠性与实测 | [运行单与审计补偿](architecture/workflow-run-reliability.md)、[停止确认与容量](architecture/workflow-stop-capacity.md) |
| 有界排队 | [PostgreSQL 队列设计与双 Lab 实测](architecture/workflow-run-queue.md)、[隔离环境复测](../../scripts/runtime/README.md) |
| 工作流可观测性 | [积压快照与延迟口径](architecture/workflow-run-observability.md) |
| 公开测试与计分 | [测试内排行榜](architecture/exam-leaderboard.md)、[公开参加与三组查榜实测](verification/2026-11-19-public-tests.md) |
| 隐藏用例评测 | [集群槽位、迁移与观测](architecture/standard-training.md#隐藏用例的集群槽位)、[回归用例](../../scripts/runtime/README.md#隐藏评测与试跑混合负载) |
| 交卷和评测通知 | [Lab 发送与 User 消费](architecture/workflow-run-reliability.md#交卷与评测结果通知)、[升级顺序](../../docs/ops/本地运行说明.md#已有数据库升级) |
| 接口联调 | [错误处理](architecture/ERROR_HANDLING.md)、[Apifox 导入](apifox-import-guide.md) |

回到[项目文档](../../docs/README.md)。
