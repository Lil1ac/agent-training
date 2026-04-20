# ioDraw 图稿放置说明

可编辑源文件目录：`docs/thesis/iodraw/`

建议导出位置：`docs/thesis/media/`

> 使用方式：用 ioDraw 或 draw.io 分别打开对应 `.drawio` 文件，单独导出 SVG 或 PNG。插入 Word 时正文中只保留图下方题注，不要把题注写进图片内部。

## 正文图稿对应关系

| 章节 | 图号 | 图名 | 图稿文件 | 建议插入位置 | 导出文件名建议 |
|---|---|---|---|---|---|
| 第2章 相关理论与技术基础 | 图2-1 | 工作流 DAG 示例图 | `fig-2-1-workflow-dag.drawio` | 2.1 智能体与工作流编排技术 | `figure-2-1-workflow-dag.svg` |
| 第3章 系统需求分析 | 图3-1 | 学生用例图 | `fig-3-1-student-usecase.drawio` | 3.5.1 学生用例 | `figure-3-1-student-usecase.svg` |
| 第3章 系统需求分析 | 图3-2 | 教师与管理员用例图 | `fig-3-2-teacher-admin-usecase.drawio` | 3.5.2 教师与管理员用例 | `figure-3-2-teacher-admin-usecase.svg` |
| 第3章 系统需求分析 | 图3-3 | 系统核心业务流程图 | `fig-3-3-core-business-flow.drawio` | 3.5.3 核心用例场景描述 | `figure-3-3-core-business-flow.svg` |
| 第4章 系统总体设计 | 图4-1 | 系统总体架构图 | `fig-4-1-system-architecture.drawio` | 4.1.1 分层架构设计 | `figure-4-1-system-architecture.svg` |
| 第4章 系统总体设计 | 图4-2 | 系统模块图 | `fig-4-2-system-modules.drawio` | 4.2.2 核心服务模块 | `figure-4-2-system-modules.svg` |
| 第4章 系统总体设计 | 图4-3 | 数据库 ER 图 | `fig-4-3-database-er.drawio` | 4.3.1 核心实体设计 | `figure-4-3-database-er.svg` |
| 第4章 系统总体设计 | 图4-4 | 关键运行链路图 | `fig-4-4-runtime-link.drawio` | 4.5 关键运行链路设计 | `figure-4-4-runtime-link.svg` |
| 第5章 系统核心模块设计与实现 | 图5-1 | Sync-Before-Run 运行前同步链路时序图 | `fig-5-1-sync-before-run.drawio` | 5.1.3 运行前同步链路 | `figure-5-1-sync-before-run.svg` |
| 第5章 系统核心模块设计与实现 | 图5-2 | App Pool 池化架构示意图 | `fig-5-2-apppool-architecture.drawio` | 5.2.2 池化架构设计 | `figure-5-2-apppool-architecture.svg` |
| 第5章 系统核心模块设计与实现 | 图5-3 | App Pool 原子分配流程图 | `fig-5-3-apppool-atomic-allocation.drawio` | 5.2.3 原子分配机制 | `figure-5-3-apppool-atomic-allocation.svg` |
| 第5章 系统核心模块设计与实现 | 图5-4 | 三源一致性架构与补偿机制示意图 | `fig-5-4-three-source-consistency.drawio` | 5.2.5 三源一致性与异常补偿 | `figure-5-4-three-source-consistency.svg` |
| 第5章 系统核心模块设计与实现 | 图5-5 | Step Protocol 校验与状态推进流程图 | `fig-5-5-step-protocol-state-flow.drawio` | 5.3.4 步骤校验与状态推进机制 | `figure-5-5-step-protocol-state-flow.svg` |
| 第5章 系统核心模块设计与实现 | 图5-6 | 可视化编辑器架构图 | `fig-5-6-workflow-editor-architecture.drawio` | 5.4.1 可视化编辑器总体设计 | `figure-5-6-workflow-editor-architecture.svg` |
| 第5章 系统核心模块设计与实现 | 图5-7 | 变量上下文分析示意图 | `fig-5-7-variable-context-analysis.drawio` | 5.4.3 变量上下文分析与配置辅助 | `figure-5-7-variable-context-analysis.svg` |
| 第5章 系统核心模块设计与实现 | 图5-8 | 执行轨迹实体关系图 | `fig-5-8-execution-trace-er.drawio` | 5.5.2 轨迹数据结构设计 | `figure-5-8-execution-trace-er.svg` |
| 第5章 系统核心模块设计与实现 | 图5-9 | 执行轨迹查询与复盘界面示意图 | `fig-5-9-execution-review-flow.drawio` | 5.5.3 运行记录查询与复盘支持 | `figure-5-9-execution-review-flow.svg` |
| 第6章 系统测试与分析 | 图6-1 | 性能优化对比图 | `fig-6-1-performance-optimization.drawio` | 6.3.1 App 槽位分配性能 | `figure-6-1-performance-optimization.svg` |

## 放置原则

- 第1章不放图，避免绪论中过早堆叠系统细节。
- 第2章只保留工作流 DAG 图，技术对比内容放在正文表格中。
- 第3章保留两张用例图和一张核心业务流程图，用于说明角色边界和业务闭环。
- 第4章按“总体架构、系统模块、数据模型、关键链路”的顺序放图。
- 第5章按正文模块顺序放图，不再保留旧图集中的语音模块图、双模式对比图、Redis 综合应用图等重复图。
- 第6章只保留性能优化对比图，测试用例和性能记录使用表格。
