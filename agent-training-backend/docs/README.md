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
| [architecture/teaching-gateway.md](architecture/teaching-gateway.md) | 教学网关历史设计：任务底图、受控编辑概念与 WorkflowAdapter 合并/校验思路（当前主路径以全量透传与 `template_graph`、`standard_step_protocol` 为准） |
| [architecture/standard-training.md](architecture/standard-training.md) | 标准演练模式设计（含完整 REST 清单与预检/池交叉引用） |
| [architecture/lab-frontend-backend-map.md](architecture/lab-frontend-backend-map.md) | Lab 相关 API 前缀与前后端路由对照 |
| [architecture/ERROR_HANDLING.md](architecture/ERROR_HANDLING.md) | 错误处理 |
| [architecture/SILENT_RETRY_MECHANISM.md](architecture/SILENT_RETRY_MECHANISM.md) | 静默重试机制 |

**毕设向长篇**（App 池设计全文、语音实现附录、DSL 叙事）：集中在全仓 [`docs/graduation-thesis-obsidian/`](../graduation-thesis-obsidian/README.md) 的 `modules/M09-lab-pool-应用池与并发/`、`modules/M10-lab-speech-实训语音/` 与根目录 `工作流DSL与Dify同步.md`；与本目录 `workflow-architecture.md`（§8 池与锁）分工，避免重复维护。

## 三、Dify 与 API 分析（参考）

| 文档 | 说明 |
|------|------|
| [DIFY_WORKFLOW_DSL_ANALYSIS.md](DIFY_WORKFLOW_DSL_ANALYSIS.md) | Dify 工作流 **DSL YAML 结构**分析（字段/节点形态参考） |
| [DIFY_DSL_ENGINE_AND_KNOWLEDGE_SUMMARY.md](DIFY_DSL_ENGINE_AND_KNOWLEDGE_SUMMARY.md) | **Console 草稿执行 vs Training 传 graph** 两条路径与知识库上下文差异 |
| [DIFY_API_ANALYSIS.md](DIFY_API_ANALYSIS.md) | Dify API 分析 |
| [DIFY-app-api/](DIFY-app-api/) | 发布态 Workflow/文件/parameters 等 API 说明 |

---

**推荐阅读顺序**：新人先看 [DEVELOPER_GUIDE.md](DEVELOPER_GUIDE.md) 与 [ARCH_PRINCIPLES.md](architecture/ARCH_PRINCIPLES.md)，再按需查阅 [workflow-architecture](architecture/workflow-architecture.md)、[API_DOCS](API_DOCS.md) 和 [DIFY-app-api/java-dify-app-sdk.md](DIFY-app-api/java-dify-app-sdk.md)。
