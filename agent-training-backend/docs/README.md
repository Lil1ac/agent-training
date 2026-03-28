# 文档索引 (docs)

本目录为 **agent-training-backend** 项目文档根目录，按用途与历史分层组织。

**全仓文档中心**（运维 Runbook、论文索引、前端实训指南）：[../../docs/README.md](../../docs/README.md)。

## 一、开发与规范

| 文档 | 说明 |
|------|------|
| [DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md) | 开发手册：新功能添加流程、规范检查点、Facade/Client 使用、分页/日志/异常、IDE/Maven、测试与部署、常见问题、核心类与配置 |
| [API_DOCS.md](API_DOCS.md) | 动态创建 Dify 应用与 API Key 的 HTTP API 说明（网关路径、请求/响应示例） |
| [DIFY-app-api/java-dify-app-sdk.md](DIFY-app-api/java-dify-app-sdk.md) | 发布态 SDK（`com.dify.infra.app`）使用说明：Workflow 运行、文件上传、AppInfo 等 |

## 二、架构设计

| 文档 | 说明 |
|------|------|
| [architecture/ARCH_PRINCIPLES.md](architecture/ARCH_PRINCIPLES.md) | 架构宪法：模块职责、Facade 入口、认证/执行流、依赖与安全 |
| [architecture/workflow-architecture.md](architecture/workflow-architecture.md) | 工作流保存与执行架构：全量透传、执行前即时同步、EXPERIMENT/STANDARD 双模式、分层与 MapStruct |
| [architecture/teaching-gateway.md](architecture/teaching-gateway.md) | 教学网关：任务底图、allowed_nodes、graph_config、WorkflowAdapter 合并与校验（与全量透传的关系见文档内说明） |
| [architecture/standard-training.md](architecture/standard-training.md) | 标准演练模式设计（含完整 REST 清单与预检/池交叉引用） |
| [architecture/lab-frontend-backend-map.md](architecture/lab-frontend-backend-map.md) | Lab 相关 API 前缀与前后端路由对照 |
| [architecture/ERROR_HANDLING.md](architecture/ERROR_HANDLING.md) | 错误处理 |
| [architecture/SILENT_RETRY_MECHANISM.md](architecture/SILENT_RETRY_MECHANISM.md) | 静默重试机制 |

**毕设向长篇**（App 池设计全文、语音实现附录、DSL 叙事）：集中在全仓 [`docs/graduation-thesis-obsidian/`](../graduation-thesis-obsidian/README.md) 的 `modules/M09-lab-pool-应用池与并发/`、`modules/M10-lab-speech-实训语音/` 与根目录 `工作流DSL与Dify同步.md`；与本目录 `workflow-architecture.md`（§8 池与锁）分工，避免重复维护。

## 三、内部（非论文引用）

| 文档 | 说明 |
|------|------|
| [internal/README.md](internal/README.md) | 本目录用途说明 |
| [internal/VIBE_RULES.md](internal/VIBE_RULES.md) | AI 协作守则（原 `architecture/VIBE_RULES.md`） |

## 四、Dify 与 API 分析（参考）

| 文档 | 说明 |
|------|------|
| [DIFY_WORKFLOW_DSL_ANALYSIS.md](DIFY_WORKFLOW_DSL_ANALYSIS.md) | Dify 工作流 **DSL YAML 结构**分析（字段/节点形态参考） |
| [DIFY_DSL_ENGINE_AND_KNOWLEDGE_SUMMARY.md](DIFY_DSL_ENGINE_AND_KNOWLEDGE_SUMMARY.md) | **Console 草稿执行 vs Training 传 graph** 两条路径与知识库上下文差异（与上表互补，非重复） |
| [DIFY_API_ANALYSIS.md](DIFY_API_ANALYSIS.md) | Dify API 分析 |
| [DIFY-app-api/](DIFY-app-api/) | 发布态 Workflow/文件/parameters 等 API 说明（DIFY工作流API、聊天工作流API、知识库API 等） |

## 五、历史与迁移

| 文档 | 说明 |
|------|------|
| [history/REFACTOR_LOG.md](history/REFACTOR_LOG.md) | 重构复盘：从单体到多模块与微服务的演进、当前模块与端口；**§8** 含原 VIBE_PROGRESS 合并摘录 |

（早期「迁移 Checklist」与 `refactor_v1` 草稿已移除；细节以 `REFACTOR_LOG` 为准。）

## 六、数据库与脚本

- [sql/](sql/)：建表、约束、迁移等 SQL 脚本（如 `V20240101_add_task_constraints.sql`、`add_completed_steps.sql`、`allow_null_graph_data.sql`）

---

**推荐阅读顺序**：新人先看 [DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md) 与 [ARCH_PRINCIPLES.md](architecture/ARCH_PRINCIPLES.md)，再按需查阅 [workflow-architecture](architecture/workflow-architecture.md)、[API_DOCS](API_DOCS.md) 和 [DIFY-app-api/java-dify-app-sdk.md](DIFY-app-api/java-dify-app-sdk.md)。
