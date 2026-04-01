# 毕设论文向 Markdown（仓库权威）

**全仓文档地图**：[docs/README.md](../README.md)（运维、论文索引、与本目录的关系）。

本目录存放 **加细后的论文向 Markdown**，与工程内 `agent-training-backend/docs/architecture` 互补：后者偏 **实现与权威**；本目录偏 **分模块叙述、答辩话术、图表与锚点**。

## 与 Obsidian 的配合（避免双份维护）

**推荐**：在 Obsidian 中把 **本文件夹** 直接作为库根打开；若习惯使用 `D:\学习\毕业设计\项目文档`，请在该路径创建 **指向本目录的目录联接**（junction），不要同时在两处各保存一份 `modules\` 再手动同步。

若必须一次性拷贝到其它机器，可用 PowerShell 将整个 `graduation-thesis-obsidian` 复制到目标库根（含 `modules\`、`运维观测\`）。

## 根目录主要文件

| 文件 | 用途 |
|------|------|
| `00-MOC-项目文档总览.md` | 总目录 + 论文章节映射 |
| `系统模块总览与数据流.md` | Maven 模块、service-lab 子域、Mermaid 数据流 |
| `功能清单-与实现对照-当前版.md` | 能力 ↔ 代码锚点 |
| `工作流DSL与Dify同步.md` | DSL 同步（论文向）；工程权威见 `agent-training-backend/docs/architecture/workflow-architecture.md` |
| `微服务架构与Feign边界.md` | 微服务与 Feign 详述 |
| `架构重构-计划完成度核对.md` | 对照重构计划与落地取舍 |
| `沐曦GPU插件开发总结.md` | Dify 沐曦算力插件（与主平台并列） |
| `文生图接入总结.md` | MuXi 文生图 Tool 插件与实训系统适配总结 |
| `运维观测/app-pool-observability.md` | 指标与告警 |
| `运维观测/app-pool-ops-sop.md` | 运维 SOP |
| `modules/README.md` | M01–M13 模块笔记索引 |
| `modules/M09-lab-pool-应用池与并发/概览与论文要点.md` | App 池：系统上下文 + 论文提纲 |
| `modules/M09-lab-pool-应用池与并发/设计与优化-长文.md` | App 池：设计与并发长篇 |
| `modules/M10-lab-speech-实训语音/语音模块.md` | 语音：架构与论文要点 |
| `modules/M10-lab-speech-实训语音/实现与技术附录.md` | 语音：实现长文与排障 |
| `文生图接入总结.md` | 文生图：Dify Tool 插件、工具节点、结果直显 |
| `modules/M01-*.md` …（单文件模块） | 其余微服务/子域分模块详述 |

**论文索引与代码锚点**：[docs/00_Thesis_Vault/README.md](../00_Thesis_Vault/README.md)。**论文章节 ↔ 工程路径**：[Obsidian章节与仓库素材映射.md](../00_Thesis_Vault/Obsidian章节与仓库素材映射.md)。
