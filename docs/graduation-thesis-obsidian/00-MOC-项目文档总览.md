# 项目文档总览（MOC）

> 本目录为 **Agent 实训平台** 毕设论文素材库。可用 Obsidian 直接打开此目录作为库根。

---

## 论文输出目录

| 目录 | 说明 |
|------|------|
| [docs/thesis/](../thesis/) | 论文正文素材：大纲、图表、代码片段 |
| [docs/ops/](../ops/) | 运维文档：JWT/SSO、部署、性能优化 |

---

## 论文章节索引

| 章节 | 核心素材 | 关键点 |
|------|----------|--------|
| **第1章 绪论** | [[微服务架构与Feign边界]] | 研究背景、技术选型、微服务架构 |
| **第2章 相关技术** | [[微服务架构与Feign边界]] + [[modules/M03-infrastructure-Dify双通道SDK]] | Dify、Spring Cloud、Vue3 |
| **第3章 需求分析** | [[系统模块总览与数据流]] + [[功能清单-与实现对照-当前版]] | 用户用例、功能需求 |
| **第4章 架构设计** | [[微服务架构与Feign边界]] + [[系统模块总览与数据流]] | 微服务划分、API设计、Redis应用 |
| **第5章 App池** ⭐ | [[modules/M09-lab-pool-应用池与并发/概览与论文要点]] + [[modules/M09-lab-pool-应用池与并发/设计与优化-长文]] | 池化、SKIP LOCKED、三源一致 |
| **第5章 双模式实训** | [[modules/M07-lab-standard-标准演练]] + [[modules/M08-lab-workflow-学生工作流与自由实验]] | STANDARD/EXPERIMENT、步骤协议 |
| **第5章 工作流** | [[工作流DSL与Dify同步]] | Sync-Before-Run、SSOT |
| **第5章 语音** | [[modules/M10-lab-speech-实训语音/语音模块]] | TTS/STT、advanced-chat 模式 |
| **第5章 前端** | [[modules/M13-web-前端工程]] | Vue Flow、增量变更 |
| **第5章 任务** | [[modules/M06-task-任务仓库与教学定义]] | Step Protocol |
| **第5章 轨迹** | [[modules/M11-execution-执行轨迹与统计]] | 轨迹记录、统计聚合 |
| **第5章 Dify SDK** | [[modules/M03-infrastructure-Dify双通道SDK]] | Console/Published 双通道 |
| **第5章 知识库** | [[modules/M13-knowledge-base-知识库核心模块]] | Dify 知识库集成 |
| **第7章 扩展** | [[沐曦GPU插件开发总结]] + [[文生图接入总结]] | GPU算力、插件开发 |
| **运维/部署** | [[运维观测/app-pool-ops-sop]] | SOP、告警、扩容 |

---

## 模块文档（M01-M13）

| 模块 | 文件 | 说明 |
|------|------|------|
| M01 | [[modules/M01-common-公共模块与统一响应]] | ApiResponse、异常处理 |
| M02 | [[modules/M02-api-Feign与DTO契约]] | Feign接口、DTO定义 |
| M03 | [[modules/M03-infrastructure-Dify双通道SDK]] | Console/Published SDK |
| M04 | [[modules/M04-gateway-服务网关]] | 网关路由、JWT鉴权 |
| M05 | [[modules/M05-user-用户与审计]] | 用户管理、审计日志 |
| M06 | [[modules/M06-task-任务仓库与教学定义]] | 任务定义、Step Protocol |
| M07 | [[modules/M07-lab-standard-标准演练]] | STANDARD模式、状态机 |
| M08 | [[modules/M08-lab-workflow-学生工作流与自由实验]] | EXPERIMENT模式、SSOT |
| M09 | [[modules/M09-lab-pool-应用池与并发/概览与论文要点]] | App池核心设计 |
| M10 | [[modules/M10-lab-speech-实训语音/语音模块]] | TTS/STT语音 |
| M11 | [[modules/M11-execution-执行轨迹与统计]] | 执行轨迹、统计 |
| M12 | [[modules/M12-dify-admin-Dify管理面]] | Dify管理能力 |
| M13 | [[modules/M13-web-前端工程]] | Vue Flow、前端架构 |
| K | [[modules/M13-knowledge-base-知识库核心模块]] | 知识库集成 |

---

## 核心文档

| 文档 | 说明 |
|------|------|
| [[系统模块总览与数据流]] | Maven模块、服务端口、API前缀速查 |
| [[功能清单-与实现对照-当前版]] | 功能 ↔ 代码完整对照，已下线项标注 |
| [[微服务架构与Feign边界]] | 微服务划分、Feign边界、依赖无环 |
| [[工作流DSL与Dify同步]] | Sync-Before-Run、SSOT策略 |
| [[架构重构-计划完成度核对]] | 重构进度追踪 |

---

## 运维文档

| 文档 | 说明 |
|------|------|
| [[运维观测/app-pool-ops-sop]] | App池运维SOP |
| [[运维观测/app-pool-observability]] | App池可观测性 |
| [[../ops/JWT与水杉SSO登录开发总结]] | SSO/JWT实现 |
| [[../ops/前端构建优化]] | 前端构建优化 |
| [[../ops/后端性能优化]] | 后端性能优化 |

---

## 工程文档桥接

| 主题 | 论文素材 | 后端工程 |
|------|----------|----------|
| 微服务架构 | [[微服务架构与Feign边界]] | `agent-training-backend/docs/architecture/ARCH_PRINCIPLES.md` |
| 工作流执行 | [[工作流DSL与Dify同步]] | `agent-training-backend/docs/architecture/workflow-architecture.md` |
| 标准演练 | [[modules/M07-lab-standard-标准演练]] | `agent-training-backend/docs/architecture/standard-training.md` |
| 教学网关 | [[modules/M06-task-任务仓库与教学定义]] | `agent-training-backend/docs/architecture/teaching-gateway.md` |
| App池 | [[modules/M09-lab-pool-应用池与并发/概览与论文要点]] | `agent-training-backend/docs/architecture/workflow-architecture.md` §8 |

---

## 快速访问

- [论文完整大纲](../thesis/论文完整大纲.md) — 7章完整章节
- [论文架构图集](../thesis/论文架构图集.md) — 18张 Mermaid 图表
- [论文关键代码片段](../thesis/论文关键代码片段.md) — SQL/Java/TS 代码
- [已完成功能清单](../thesis/已完成功能与待完成工作.md) — 功能进度追踪
- [论文写作核心逻辑链](../thesis/论文写作核心逻辑链.md) — **"现状-缺失-设计-改进"问题导向型写作框架**
