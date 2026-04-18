# 毕业论文文档

> 论文写作专用目录，基于项目代码与 `graduation-thesis-obsidian/` 素材库。

---

## 论文正文（可直接引用）

| 文件 | 内容 | 状态 |
|------|------|------|
| [论文正文/00-摘要.md](论文正文/00-摘要.md) | 中文摘要 | 已完成初稿 |
| [论文正文/01-第1章-绪论.md](论文正文/01-第1章-绪论.md) | 第1章 绪论 | 已完成初稿 |
| [论文正文/02-第2章-相关技术与理论基础.md](论文正文/02-第2章-相关技术与理论基础.md) | 第2章 相关技术与理论基础 | 已完成初稿 |
| [论文完整大纲.md](论文完整大纲.md) | 7章完整大纲 | 最新，含实训特色 |
| [论文架构图集.md](论文架构图集.md) | 18张 Mermaid 图表 | 可直接导出 |
| [论文关键代码片段.md](论文关键代码片段.md) | SQL/Java/TypeScript 代码 | 可直接引用 |
| [已完成功能与待完成工作.md](已完成功能与待完成工作.md) | 功能清单 + 进度追踪 | 维护用 |
| [论文写作核心逻辑链.md](论文写作核心逻辑链.md) | **"现状-缺失-设计-改进"问题导向型写作框架** | 核心叙事逻辑 |

---

## 图表快速索引

| 论文章节 | 图表编号 | 说明 |
|----------|----------|------|
| 第4章 | 图4-1 ~ 图4-8 | 系统架构、部署、ER、API对比、Redis应用 |
| 第5章 | 图5-1 ~ 图5-10 | App池状态机、三源一致、Sync-Before-Run、双模式、状态机 |
| 第6章 | 图6-1 ~ 图6-2 | 性能优化、进度甘特图 |

**使用方法**：打开 [论文架构图集.md](论文架构图集.md) → 复制 Mermaid 代码 → 粘贴到 [mermaid.live](https://mermaid.live) → 导出 PNG/SVG

---

## 按论文章节查找素材

| 章节 | 核心素材 | 位置 |
|------|----------|------|
| 第1章 绪论 | 研究背景、技术选型、微服务架构 | `graduation-thesis-obsidian/微服务架构与Feign边界.md` |
| 第2章 相关技术 | Dify、Spring Cloud、Vue3 | `微服务架构与Feign边界.md` + `M03-Dify双通道SDK.md` |
| 第3章 需求分析 | 用例图、功能需求 | `系统模块总览与数据流.md` + `功能清单.md` |
| 第4章 架构设计 | 微服务划分、API设计 | `微服务架构与Feign边界.md` + `系统模块总览与数据流.md` |
| 第5章 App池 | 池化设计、SQL优化 | `M09-lab-pool/概览与论文要点.md` + `M09-lab-pool/设计与优化-长文.md` |
| 第5章 双模式实训 | STANDARD/EXPERIMENT | `M07-lab-standard-标准演练.md` + `M08-lab-workflow-学生工作流与自由实验.md` |
| 第5章 工作流 | Sync-Before-Run | `工作流DSL与Dify同步.md` |
| 第5章 语音 | TTS/STT | `M10-lab-speech-实训语音/语音模块.md` |
| 第5章 前端 | Vue Flow | `M13-web-前端工程.md` |
| 第7章 扩展 | 插件开发 | `沐曦GPU插件开发总结.md` + `文生图接入总结.md` |

---

## 写作进度追踪

| 章节 | 字数目标 | 当前状态 |
|------|----------|----------|
| 第1章 绪论 | 2000字 | 已完成初稿 |
| 第2章 相关技术 | 2000字 | 已完成初稿 |
| 第3章 需求分析 | 2000字 | 大纲完成 |
| 第4章 架构设计 | 3000字 | 素材完整 |
| 第5章 核心模块 | 5000字 | AppPool草稿完成 |
| 第6章 系统测试 | 2000字 | 待撰写 |
| 第7章 总结 | 1000字 | 待撰写 |
| 参考文献 | 15-20篇 | 待补充 |

---

## 素材来源索引

```
docs/graduation-thesis-obsidian/    ← 论文素材库（13个模块）
├── 00-MOC-项目文档总览.md         ← 按章节索引的 MOC
├── 功能清单-与实现对照-当前版.md   ← 功能 ↔ 代码对照
├── 系统模块总览与数据流.md        ← 服务模块速查
├── 微服务架构与Feign边界.md       ← 第1/4章素材
├── 工作流DSL与Dify同步.md         ← 第5章素材
└── modules/
    ├── M01-common-公共模块与统一响应.md
    ├── M02-api-Feign与DTO契约.md
    ├── M03-infrastructure-Dify双通道SDK.md
    ├── M04-gateway-服务网关.md
    ├── M05-user-用户与审计.md
    ├── M06-task-任务仓库与教学定义.md
    ├── M07-lab-standard-标准演练.md
    ├── M08-lab-workflow-学生工作流与自由实验.md
    ├── M09-lab-pool-应用池与并发/
    ├── M10-lab-speech-实训语音/
    ├── M11-execution-执行轨迹与统计.md
    ├── M12-dify-admin-Dify管理面.md
    ├── M13-web-前端工程.md
    └── M13-knowledge-base-知识库核心模块.md

agent-training-backend/docs/       ← 后端工程文档（工程权威）
├── architecture/
│   ├── ARCH_PRINCIPLES.md
│   ├── workflow-architecture.md
│   ├── teaching-gateway.md
│   ├── standard-training.md
│   └── lab-frontend-backend-map.md
└── DEVELOPER_GUIDE.md

docs/ops/                           ← 运维文档（附录）
├── JWT与水杉SSO登录开发总结.md
├── 前端构建优化.md
└── 后端性能优化.md
```

---

## 已删除/归档文档

| 原路径 | 处理方式 | 原因 |
|--------|----------|------|
| `graduation-thesis-obsidian/论文完整大纲.md` | 已删除 | 与 `thesis/论文完整大纲.md` 重复 |
| `docs/archive/` | 已归档 | 历史文档，不再维护 |
