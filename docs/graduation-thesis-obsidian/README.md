# 毕设 Obsidian 笔记（仓库镜像）

**全仓文档地图**：[docs/README.md](../README.md)（运维、论文索引、与本目录的关系）。

本目录存放 **加细后的论文向 Markdown**，与工程内 `agent-training-backend/docs/architecture` 互补：后者偏 **实现与权威**；本目录偏 **分模块叙述、答辩话术、图表与锚点**。

## 同步到本地 Obsidian 库

将本目录 **合并复制** 到你的 Obsidian 根目录（例如 `D:\学习\毕业设计\项目文档`）：

**PowerShell（示例）**

```powershell
$src = "d:\prog\agent-training\docs\graduation-thesis-obsidian"
$dst = "D:\学习\毕业设计\项目文档"
Copy-Item -Path "$src\*.md" -Destination $dst -Force
Copy-Item -Path "$src\运维观测\*" -Destination "$dst\运维观测\" -Force
```

**说明**

- `工作流DSL与Dify同步.md`、`微服务架构与Feign边界.md`、`运维观测\*.md` 为 **详细版**，可 **覆盖** Obsidian 中同名旧文件（建议先备份）。
- `app-pool-模块分解与论文表述.md` 为 **新增**，与原有长篇 [[app-pool-design-and-optimization]] **配合使用**，不必删除原长文。
- `speech-tts-stt-毕设模块详解.md` 为 **新增**；若已有超长 `speech-tts-stt-implementation.md`，可保留长文作附录，以本文件作正文章节。

## 文件列表

| 文件 | 用途 |
|------|------|
| `00-MOC-项目文档总览.md` | 总目录 + 论文章节映射 |
| `系统模块总览与数据流.md` | Maven 模块、service-lab 子域、Mermaid 数据流（与代码同步） |
| `功能清单-与实现对照-当前版.md` | 能力 ↔ 代码锚点；已下线项说明 |
| `工作流DSL与Dify同步.md` | DSL 同步模块详述 |
| `微服务架构与Feign边界.md` | 微服务与 Feign 详述 |
| `app-pool-模块分解与论文表述.md` | App 池分解 + 论文话术 |
| `运维观测/app-pool-observability.md` | 指标与告警详述 |
| `运维观测/app-pool-ops-sop.md` | 运维 SOP 详述 |
| `speech-tts-stt-毕设模块详解.md` | 语音模块详述（精简叙事） |

**全仓文档地图**：[docs/README.md](../README.md)。论文索引：[docs/00_Thesis_Vault/README.md](../00_Thesis_Vault/README.md)。**论文章节 ↔ 工程路径对照**：[Obsidian章节与仓库素材映射.md](../00_Thesis_Vault/Obsidian章节与仓库素材映射.md)。
