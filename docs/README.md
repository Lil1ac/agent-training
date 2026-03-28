# 文档中心（全仓库索引）

**建议从这里开始**：下文按「工程权威 → 全仓说明与论文素材 → 本地论文库」分层，避免在多处重复维护同一事实。

## 三层分工

| 层级 | 位置 | 用途 |
| --- | --- | --- |
| 工程权威（与后端代码同步） | [agent-training-backend/docs/README.md](../agent-training-backend/docs/README.md) | 架构、API、Dify/SDK、错误处理、SQL、开发手册 |
| 全仓说明（本 `docs/` 目录） | 本页及以下链接 | 运维 Runbook、实训测试指南、论文索引、Obsidian 镜像、归档 |
| 论文叙述主本（本地） | `D:\学习\毕业设计\项目文档`（Obsidian） | 绪论、需求、章节正文、答辩话术；技术细节用链接指回仓库 |

## 运维与部署（`docs/ops/`）

| 文档 | 说明 |
| --- | --- |
| [ops/本地运行说明.md](ops/本地运行说明.md) | 多 Profile（dev/prod）、本地启动要点 |
| [ops/生产环境部署说明.md](ops/生产环境部署说明.md) | 环境变量、安全、各服务变量清单 |
| [ops/部署到云主机步骤.md](ops/部署到云主机步骤.md) | 云主机 SSH 与部署操作步骤 |

详见 [ops/README.md](ops/README.md)。

## 产品与前端指南（`docs/guides/`）

| 文档 | 说明 |
| --- | --- |
| [guides/实训功能前端入口与测试说明.md](guides/实训功能前端入口与测试说明.md) | 标准演练/自由实验路由、运行记录与双条 trace 对比、预检与自测步骤（与当前代码一致） |

详见 [guides/README.md](guides/README.md)。

## 论文与毕设素材

| 路径 | 说明 |
| --- | --- |
| [00_Thesis_Vault/README.md](00_Thesis_Vault/README.md) | 论文素材库：架构文档锚点、实现类索引 |
| [00_Thesis_Vault/Obsidian章节与仓库素材映射.md](00_Thesis_Vault/Obsidian章节与仓库素材映射.md) | 论文章节 ↔ 仓库技术源对照 |
| [graduation-thesis-obsidian/README.md](graduation-thesis-obsidian/README.md) | 可合并复制到 Obsidian 的分模块详述 + PowerShell 示例 |
| [00_Thesis_Vault/pruning-scan-report.md](00_Thesis_Vault/pruning-scan-report.md) | 前端依赖冗余扫描快照 |

**Obsidian**：正文与 MOC 以 `D:\学习\毕业设计\项目文档` 为准；与仓库同步时优先使用 `graduation-thesis-obsidian/` 内说明。

## 归档

| 路径 | 说明 |
| --- | --- |
| [archive/README.md](archive/README.md) | 已实施或过时的设计草案 |

## 子项目入口

| 项目 | 文档 |
| --- | --- |
| 前端 | [agent-training-web/README.md](../agent-training-web/README.md) |
| 后端 | [agent-training-backend/README.md](../agent-training-backend/README.md)、[agent-training-backend/docs/README.md](../agent-training-backend/docs/README.md) |

## 根目录遗留链接

以下文件仍在 `docs/` **根目录**保留为**重定向**，若书签指向旧路径仍会打开并跳到新位置：

- `本地运行说明.md` → `ops/本地运行说明.md`
- `生产环境部署说明.md` → `ops/生产环境部署说明.md`
- `部署到云主机步骤.md` → `ops/部署到云主机步骤.md`
- `实训功能前端入口与测试说明.md` → `guides/实训功能前端入口与测试说明.md`
