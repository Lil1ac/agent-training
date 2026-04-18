# 毕设论文素材库（Obsidian）

> 本目录为论文素材权威来源，与工程内 `agent-training-backend/docs/architecture` 互补

---

## 目录结构

```
graduation-thesis-obsidian/
├── 00-MOC-项目文档总览.md    ← 导航总览（必读）
├── modules/                   ← 13个模块文档（M01-M13）
│   ├── M01-common-公共模块与统一响应.md
│   ├── M02-api-Feign与DTO契约.md
│   ├── M03-infrastructure-Dify双通道SDK.md
│   ├── M04-gateway-服务网关.md
│   ├── M05-user-用户与审计.md
│   ├── M06-task-任务仓库与教学定义.md
│   ├── M07-lab-standard-标准演练.md
│   ├── M08-lab-workflow-学生工作流与自由实验.md
│   ├── M09-lab-pool-应用池与并发/        ← App池核心（长文+概览）
│   ├── M10-lab-speech-实训语音/          ← 语音模块
│   ├── M11-execution-执行轨迹与统计.md
│   ├── M12-dify-admin-Dify管理面.md
│   ├── M13-web-前端工程.md
│   └── M13-knowledge-base-知识库核心模块.md
├── 运维观测/                  ← 可观测性文档
├── 功能清单-与实现对照-当前版.md  ← 功能 ↔ 代码对照
├── 系统模块总览与数据流.md      ← 服务模块速查
├── 微服务架构与Feign边界.md    ← 微服务划分
├── 工作流DSL与Dify同步.md      ← Sync-Before-Run
├── 沐曦GPU插件开发总结.md      ← Dify插件开发
└── 文生图接入总结.md           ← 文生图Tool插件
```

---

## 论文输出

| 文件 | 说明 |
|------|------|
| [docs/thesis/论文完整大纲.md](../thesis/论文完整大纲.md) | 7章完整大纲 |
| [docs/thesis/论文架构图集.md](../thesis/论文架构图集.md) | 18张 Mermaid 图表 |
| [docs/thesis/论文关键代码片段.md](../thesis/论文关键代码片段.md) | SQL/Java/TS 代码 |
| [docs/thesis/已完成功能与待完成工作.md](../thesis/已完成功能与待完成工作.md) | 功能清单 |
| [docs/thesis/论文写作核心逻辑链.md](../thesis/论文写作核心逻辑链.md) | **"现状-缺失-设计-改进"问题导向型写作框架** |

---

## 使用方法

1. **Obsidian 打开**：直接用 Obsidian 打开本目录作为库根
2. **论文章节定位**：打开 `00-MOC-项目文档总览.md`，按章节索引查找
3. **代码锚点**：各模块文档内含仓库路径，定位到具体类/方法

---

## 与工程文档的分工

| 类型 | 位置 | 特点 |
|------|------|------|
| **论文素材（高层叙述）** | 本目录 | 按模块组织，偏叙述、答辩话术、图表锚点 |
| **工程实现（代码权威）** | `agent-training-backend/docs/architecture/` | 详细实现、API规范、代码级权威 |
