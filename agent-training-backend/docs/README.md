# 后端文档

| 内容 | 文档 |
| --- | --- |
| 开发、构建与测试 | [开发手册](DEVELOPER_GUIDE.md)、[架构原则](architecture/ARCH_PRINCIPLES.md) |
| 工作流执行 | [工作流保存与执行](architecture/workflow-architecture.md)、[标准演练](architecture/standard-training.md)、[前后端路由](architecture/lab-frontend-backend-map.md) |
| 运行可靠性与实测 | [运行单与审计补偿](architecture/workflow-run-reliability.md)、[停止确认与容量基线](architecture/workflow-stop-capacity.md) |
| 有界排队 | [PostgreSQL 队列设计与双 Lab 实测](architecture/workflow-run-queue.md)、[隔离环境复测](../../scripts/runtime/README.md) |
| 工作流可观测性 | [积压快照与模型压测](architecture/workflow-run-observability.md) |
| 公开测试与计分 | [测试内排行榜](architecture/exam-leaderboard.md)、[公开参加与三组查榜实测](verification/2026-11-19-public-tests.md) |
| 隐藏用例评测 | [集群槽位、迁移与观测](architecture/standard-training.md#隐藏用例的集群槽位)、[同卷串行与并行的配对压测](verification/2026-11-20-parallel-evaluation/README.md)、[原有固定槽位与中断恢复](verification/2026-11-19-evaluation-slots/README.md) |
| 交卷和评测通知 | [Lab 发送与 User 消费](architecture/workflow-run-reliability.md#交卷与评测结果通知)、[升级顺序](../../docs/ops/本地运行说明.md#已有数据库升级) |
| 接口联调 | [错误处理](architecture/ERROR_HANDLING.md)、[Dify 应用管理 API](API_DOCS.md)、[Apifox 导入](apifox-import-guide.md) |
| Dify 接入 | [运行时配置](../../dify-snapshot-runtime/README.md)、[DSL 字段参考](DIFY_WORKFLOW_DSL_ANALYSIS.md)、[Dify API 参考](DIFY_API_ANALYSIS.md)、[发布态 SDK](DIFY-app-api/java-dify-app-sdk.md) |

回到[项目文档](../../docs/README.md)。
