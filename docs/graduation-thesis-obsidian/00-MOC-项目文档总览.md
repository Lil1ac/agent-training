# 项目文档总览（MOC）

#Agent实训 #毕业论文 #Obsidian

> **同步说明**：请将本目录下 `.md` **复制或覆盖**到 Obsidian 库 `D:\学习\毕业设计\项目文档`，与现有笔记合并；也可把整个 `graduation-thesis-obsidian` 当作 Git 子树维护。

本目录为 **Agent 实训平台** 毕设写作的 **Obsidian 主本（镜像）**。仓库内 `agent-training-backend/docs/architecture` 为工程权威长文；此处侧重 **论文叙事**（动机、边界、取舍、图表与代码锚点）。

## 按毕设章节使用本库

| 论文章节（示例） | 优先笔记 | 写作要点 |
|------------------|----------|----------|
| 绪论与相关技术 | [[微服务架构与Feign边界]] | Spring Cloud、网关、Dify |
| 需求分析 | 各篇「设计哲学」 | 用户角色与痛点 |
| 总体设计 | [[微服务架构与Feign边界]] | 服务划分、依赖无环 |
| 核心设计 App 池 | [[app-pool-design-and-optimization]]、[[运维观测/app-pool-observability]] | 并发、三源一致、指标 |
| 核心设计 工作流 | [[工作流DSL与Dify同步]] | Sync-Before-Run |
| 核心设计 语音 | [[speech-tts-stt-implementation]] | TTS/STT、池化 advanced-chat |
| 扩展 算力插件 | [[沐曦GPU插件开发总结]] | 与主平台并列 |
| 运维与部署 | [[运维观测/app-pool-ops-sop]]、观测篇 | SOP、告警、扩容 |

建议阅读顺序：微服务 → App 池 → DSL 同步 → 语音 → 运维。

## 系统总览（与代码同步）

- [[系统模块总览与数据流]] — Maven 模块、service-lab 子域、Mermaid 数据流
- [[功能清单-与实现对照-当前版]] — 能力 ↔ 代码；已下线项单独说明

## 核心模块

- [[app-pool-design-and-optimization]]（长篇技术稿，若已存在）
- [[app-pool-模块分解与论文表述]]（**新增**：分解 + 论文话术，与长篇配合）
- [[工作流DSL与Dify同步]]
- [[微服务架构与Feign边界]]

## 运维与观测

- [[运维观测/app-pool-observability]]
- [[运维观测/app-pool-ops-sop]]

## 专项实现

- [[speech-tts-stt-毕设模块详解]]（**新增**：语音子系统叙事）
- [[speech-tts-stt-implementation]]（可选长文附录）
- [[沐曦GPU插件开发总结]]

## 计划与工程治理

- [[架构重构-计划完成度核对]]
- [[工程-冗余扫描记录]]

## 仓库桥接

- `agent-training-backend/docs/architecture/workflow-architecture.md`
- `agent-training/docs/00_Thesis_Vault/README.md`
