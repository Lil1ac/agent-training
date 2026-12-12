# 公开测试、提交与实时排行榜

登录平台后，学员、发布者和管理员都可以从学习区的「公开测试」查看题目和排行榜。点击「参加测试」即可获得参与编号并答题。发布者在「测试管理」选择已发布且配置了通用判题的任务，为每题设置满分。发布成功后立即开放，学员可随时参加。

## 从公开目录到提交

| 操作 | 接口 | 行为 |
| --- | --- | --- |
| 浏览和发布 | `GET /api/task/tests`、`POST /api/task/tests` | 目录分页返回题数和满分。发布需要发布者权限，保存固定的试题版本。 |
| 预览和参加 | `GET /api/lab/tests/{id}`、`POST /api/lab/tests/{id}/join` | 浏览题目不会登记参与者。首次参加由 Lab 分配编号，重复点击或重试都取得同一编号。 |
| 答题 | `/api/lab/tests/{id}/work/{taskId}/standard/…` | 每个账号在每份测试中有独立进度。可以多次试跑，每题正式提交一次。 |
| 查榜 | `GET /api/lab/tests/{id}/board` | 所有登录用户可观看本场前 50 名。已核分的参与者还能看到本人名次。 |
| 核分 | Lab 自动判题 | 隐藏用例判完后数据库自动结算并更新公开测试榜单。 |

Lab 用验证后的登录身份登记参与者。`(test_id, user_id)` 在现有表中对应主键 `(exam_id,student_id)`。数据库序列负责生成公开编号，并发参加时无需锁住整个测试。编号可跳号，只用于公开展示和同分时的稳定顺序。参与者和成绩归 Lab，Task 提供测试目录、题目和不可变发布版本。首次装入时 Lab 从 Task 取得试题清单，后续请求读取本地副本。

## 计分和可见性

- 所有隐藏用例都有结论后才核定题分。分值按满分乘以通过比例计算，四舍五入保留两位小数。30 分题有两个用例，通过其中一个得 15 分。评测异常暂缓计分，与已判零分分别展示。
- 相同总分共享名次，如 1、1、3。公开榜只显示参与编号、分数和已核分题数，当前用户的个人名次可在前 50 名以外。其他参与者的答卷和隐藏评测证据仍受权限控制。
- 学习区和管理区分开显示。同一发布者可以在学习区参加测试，在管理区复核自己发布的测试。管理员可以管理全部测试。整份用例证据缺失时，可从管理区重新排队判题。

榜单设计参考了 [DOMjudge 的计分和缓存机制](https://www.domjudge.org/docs/manual/main/scoring.html)。平台在每题评测结束时结算题分并更新总分，查榜时直接读取汇总结果。历史测试的封榜规则可对照 [DOMjudge 封榜说明](https://www.domjudge.org/docs/manual/main/config-basic.html)。

## 数据归属和更新

| 环节 | 写入方 | 业务约束 |
| --- | --- | --- |
| 发布测试 | Task | 题目指向不可变的任务发布版本。公开目录和学员题目接口仅返回可公开内容。 |
| 浏览与参加 | Lab | 在本地事务中安装题目清单。浏览可直接查榜，点击参加才插入本人的参与记录。 |
| 正式交卷 | Lab | 进度、成功运行和答卷绑定测试。同一账号对同一份测试的每题只有一份正式提交，数据库核对冻结版本和运行状态。 |
| 判题和复核 | Lab | 与现有评测终态同一事务结算题分、学生总分、公开分和连续版本的成绩事件。重复结论不加分。 |
| 成绩索引 | Lab | 每份测试一个 Redis ZSet，成员是补齐位数的参与编号，分值以百分之一分整数存储。Lua 按连续版本写入绝对总分，同时更新已判题数。索引缺失时用 PostgreSQL 事件重放。 |

## 三种查榜配置

在 Lab 配置 `EXAM_BOARD_MODE` 或 `exam.board.mode`。三个模式共享交卷、复核、认证、响应格式和计分规则。

| 模式 | 查询方式 |
| --- | --- |
| `DATABASE`（默认） | PostgreSQL 成绩汇总表用覆盖索引取前 50，通过本场分数严格更高的人数加一得到本人名次。 |
| `TOP_CACHE` | 以考试及成绩版本为键，在 Redis 缓存榜首 JSON 一秒。本人名次在 PostgreSQL 计算。 |
| `ZSET` | Redis 一次脚本读取前 50、本人分数与竞争名次。Lua 的 `ZCOUNT` 使用严格大于本人分数的区间。 |

查榜事务的一致性快照覆盖本人参与记录、正式成绩版本和数据库回源。Redis 缺键、序号落后、超时都会回源。封榜的学生视图和已公布的最终榜直接读 PostgreSQL。默认每 100 毫秒触发一次后台同步，可用 `EXAM_BOARD_SYNC_MS` 调整。索引同步有独立工作线程，三个索引键在最后一次写入七天后过期，分数事件仍在 PostgreSQL。实例间重放同一批事件时，版本校验防止重复加分。[Redis 有序集合](https://redis.io/docs/latest/develop/data-types/sorted-sets/) · [ZCOUNT 边界与复杂度](https://redis.io/docs/latest/commands/zcount/)

## 升级与历史数据

存量库由维护账号在 Task、Lab 各自的库中先执行 `V20261125_exam.sql`，再执行 `V20261126_public_tests.sql` 并更新服务账号授权。[Task 基础迁移](../../agent-training-service/service-task/src/main/resources/db/migration/V20261125_exam.sql) · [Lab 基础迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261125_exam.sql)

新增标记对历史记录默认关闭。原名单、成绩和答卷按原归属归档，仍可阅读和复核。旧工作台停止收取新答卷，公开目录只收录新发布的测试。旧发布接口返回 410，避免旧客户端将带名单的试卷误发到公共目录。[Task 增量迁移](../../agent-training-service/service-task/src/main/resources/db/migration/V20261126_public_tests.sql) · [Lab 增量迁移](../../agent-training-service/service-lab/src/main/resources/db/migration/V20261126_public_tests.sql) · [服务账号授权](../../../scripts/database/README.md)

首次建库可以直接使用两模块的 `schema.sql`。学习区入口为 `/agent/learning/tests`，管理入口为 `/agent/workspace/tests`。实时榜每五秒刷新。Redis 使用十位整数成员编码，兼容 PostgreSQL 正整数编号范围。旧版成绩事件可以直接重建新版索引。

并发参加、公开榜三组对照与 Redis 恢复记录见[公开测试实测](../verification/2026-11-19-public-tests.md)。此前按预置名单比较多种规模的结果见[历史基线](../verification/2026-11-19-exam-leaderboard.md)。
