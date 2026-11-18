# 日常本地环境任务监控验收

2026-11-15 在 `http://localhost:6173/agent/` 和 PostgreSQL `agent_training_demo` 验收已发布的「角色型 Agent」。新版 Task、Lab 和前端完成切换，PostgreSQL 全库备份已核验。增量迁移 `V20261121_task_runtime_monitor_teacher.sql` 新增任务监控授权字段，`agent_task` 可读写该字段。任务照常使用发布版本 `370ecb69-3d5c-4227-94b0-19b9b9294077`，快照校验值一致。 构建、迁移与回滚备份校验（`deployment.json`）

| 核对位置 | 本次观察 |
| --- | --- |
| Dify 容量接口 | 27 次采样均为 8 个执行位，本次峰值 1，结束时为 0 |
| Lab 进程配置 | PostgreSQL 有界队列已启用，执行上限 8，等待上限 32，最长等待 60 秒 |
| PostgreSQL 生效数据 | 队列预算为 8 和 32，实际运行单的排队截止时间距创建时间正好 60 秒 |

用专用学生账号在自由实验页面运行，草稿取自已发布的教师参考图，输入「牛顿第一定律」。页面收到 `qwen-flash` 的回答，运行记录显示成功，耗时 7.89 秒。运行单由 `CLAIMED` 到 `RUNNING` 再到 `SUCCEEDED`，只派发一次。PostgreSQL 记录一条成功轨迹、三个节点快照，审计已投递。平台运行 ID 为 `00731fa7-b9da-4323-a764-367abcdea9d1`。 学生回答（`../../../../output/playwright/daily-task-monitor/student-answer.png`） · 运行记录（`../../../../output/playwright/daily-task-monitor/student-history.png`） · PostgreSQL 对账（`postgresql.json`）

| 教师页面 | 排队人数 | 运行人数 | 最久等待时间 |
| --- | ---: | ---: | --- |
| 运行前 | 0 | 0 | 无等待 |
| 运行中 | 0 | 1 | 无等待 |
| 完成后 | 0 | 0 | 无等待 |

日常账号 `teacher` 实际登录「执行统计」，页面三阶段与同一时段的 PostgreSQL 采样一致。未授权教师选同一任务时，监控请求返回 HTTP 403，页面显示「无权查看该任务的实时运行」，三个计数均未渲染。正式授权写入一条操作审计，验收临时操作者和未授权教师已停用。 授权与审计（`grant.json`） · 页面及网关响应（`page.json`） · 运行前（`../../../../output/playwright/daily-task-monitor/teacher-idle.png`） · 运行中（`../../../../output/playwright/daily-task-monitor/teacher-running.png`） · 运行归零（`../../../../output/playwright/daily-task-monitor/teacher-drained.png`） · 拒绝截图（`../../../../output/playwright/daily-task-monitor/teacher-denied.png`）

本轮用一名学生验证日常环境，排队人数始终为 0。引擎结果由真实 SSE 和实时容量对账，Dify 模型插件在验收时间窗记录一次 HTTP 200。Dify API 容器在该时间窗无匹配的运行请求访问日志。 PostgreSQL 和 Dify 采样（`samples.json`） · 脱敏 SSE（`student-stream.sse`） · 事件摘要（`sse-summary.json`） · 构建、启动及模型调用日志（`runtime-logs.txt`） · 日志时间窗（`log-scope.json`） · 证据文件校验清单（`manifest.json`）
