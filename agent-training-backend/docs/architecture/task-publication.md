# 任务发布与版本绑定

教师保存草稿时，学生继续使用原发布内容。显式发布更新才切换任务的 `published_version_id`，学生需要明确重置进度以接受新版本；历史运行保留原有版本编号。

## 数据归属

`workflowMode` 决定普通工作流或多轮聊天。Task 校验教学图的节点、连线和变量范围，允许学员补全空白配置。通用判题和知识问答另行校验完整参考图。详见[编译与执行](../../../docs/adr/ADR-002-workflow-engine.md)。

- Task：`task_repository` 保存可编辑草稿、可见状态和当前发布指针；`task_publication` 追加完整的 `TaskDTO` JSONB 快照。数据库拒绝更新已有快照。下架和软删除不会删除历史快照。
- Lab：`student_workflow.task_version_id` 在首次创建或重置时绑定发布版本。`lab_workflow_run.task_version_id` 在受理事务内从进度复制，后台排队领取不再查询当前任务版本。
- Execution：`execution_trace.task_version_id` 由 Lab 审计传入。重复投递时，任务版本也是运行身份的一部分，冲突版本不能覆盖既有轨迹。

微服务拆分保持不变。版本编号通过 Feign DTO 传递，没有跨服务 SQL JOIN、外键或远程调用嵌套的分布式写事务。历史内容通过服务身份访问 `GET /internal/tasks/{id}/versions/{versionId}`；用户令牌不能直接调用。

## 发布和读取

1. 教师和管理员的普通保存仅修改草稿，不能通过请求中的 `publishStatus`、`publishedAt` 或 `publishedVersionId` 绕过发布入口。
2. 发布在 Task 的本地事务中锁定任务行，校验模板，写入快照，再更新发布指针。任何一步失败全部回滚。
3. 比较教学内容时忽略发布时间、更新时间和列表排序。内容未变的重复发布、下架后原样上架均复用原版本，避免无意义地使学生进度失效。
4. 学生详情、列表、批量查询和 Lab 的内部读取使用当前发布快照。列表查询从 JSONB 中去除图和描述等大字段；列表排序仍使用任务当前的 `sort_order`。
5. 保存、运行、完成步骤和提交会检查进度绑定。标准模式的协议内容摘要也包含发布版本，因此只修改模板、运行类型或教学说明，也不会误用旧的完成状态。
6. 已受理的运行使用受理时冻结的版本和图；发布或重置不能改写在途、排队或已完成运行的版本。下一次新运行需要当前进度与所读取的发布版本一致。

这里没有承诺跨服务瞬时线性化：任务更新与已开始的请求可能交错，但单次运行始终保存并审计它实际接受的不可变版本。

## 从任务配置创建草稿

教师端通过网关访问以下入口。导入和 AI 生成共用任务配置校验。

| 入口 | 用途 |
| --- | --- |
| `GET /agent/api/task/manage/config/examples/meeting-notes` | 读取由实训任务 Skill 生成的内置示例。 |
| `POST /agent/api/task/manage/config/preview` | 校验导入配置，返回 `draft` 和 `warnings`。 |
| `POST /agent/api/task/manage/config/generate` | 接收 `requirement` 和可选的 `modelId`，生成并返回同样的预览。 |
| `POST /agent/api/task/manage/config` | 复验配置，创建状态为 `DRAFT` 的任务。 |
| `POST /agent/api/task/manage/practice/jobs` | 提交批量出题或已保存题目的后台试评，返回可恢复的任务摘要列表。 |
| `GET /agent/api/task/manage/practice/jobs/{id}` | 提交教师读取该任务的用例进度、反例报告和复试结果。 |
| `POST /agent/api/task/manage/practice/scenarios` | 用环境种子预览公开及隐藏用例，不落库。 |
| `POST /agent/api/task/manage/practice/generate` | 兼容原同步单题入口，返回新建题库草稿的 UUID。 |

教师可在任务配置页编辑草稿并手动发布。学生详情和批量接口提供发布版的学生模板，参考答案图保留在教师端。教师的学生任务进度表汇总两种模式，任一模式提交后，该学生的任务条目即显示「已提交」。

### 题库 AI 出题与审核

教师从题库管理提交自然语言需求。Task 按教师与请求编号去重，通过模型目录解析平台模型，使用受限方案构造 `training.flow/1` 学生起始图和教师参考图，生成题号、判题检查项和可选行为要求。模型不可传入发布状态、服务地址、图协议或任意执行代码。草稿、规则和进度在同一事务落库。出题推理、判题资源检查和 Lab 试评在事务外完成。

Task 把进度写入 `practice_authoring_job`，逐例请求 Lab 的 `/internal/practice-authoring/trial`。每次只领取一步，失去租约的工作进程不能写回。候选修正只允许更新仍归本人且未更改的草稿参考图，必须按原规则全量复试通过。单条用例、起始图与编辑中的用例仍可调用原预览接口。试评不产生学生提交。

发布前对当前参考图、每个用例、资源限制和相关资源版本核验 `practice_trials`。重新试评开始时生成新的回执，旧响应无法覆盖。验证通过后仍由教师显式发布。发布快照中不包含后台队列、凭据或反例报告。完整请求、状态和迁移步骤见[题库自动出题与试评](../../../docs/guides/Agent题库自动出题与试评.md)。

## 学生单任务详情缓存

学员自主选择练习时，通过 `GET /api/task/{id}` 读取任务说明和工作流模板。同一任务发布版本的正文可供多个学员复用。`TASK_STUDENT_SNAPSHOT_MODE` 控制这个入口的读取方式，默认 `DATABASE` 直读发布快照。
`CACHE_ASIDE` 在未命中时查询数据库并填充 Redis，供相同工作负载对照。
`PROTECTED` 在发布事务提交后预热学生正文，重复发布也会预热复用的版本。键包含任务 ID 和发布版本 ID，正文保留一小时。
每次访问先读任务表确认可见性、版本和当前排序；参考答案图不进入缓存。历史版本、教师、列表和批量入口沿用各自的数据库读取。

冷失效时，同 JVM 的重叠请求共享本次读取；跨 JVM 用两秒租约选出回源者，持锁后再读缓存，解锁时核对令牌。
其他实例以五毫秒间隔等待，超过 150 毫秒可由本实例回源。该上限仅约束轮询，Redis 网络操作还受连接和命令超时约束。
开启缓存的实例需共享同一 Redis 库，按部署环境设置 `spring.data.redis.connect-timeout` 和 `spring.data.redis.timeout`。
Redis 失败时仍可从数据库提供学生正文；旧版本键可自然过期，下架后会在访问任务表时拒绝读取。
公开测试的题面入口 `GET /api/task/tests/{id}/questions/{taskId}` 单独查询该测试绑定的题目版本。任务详情缓存的本地数据来自对同一版本的并发读取。[50 并发及停机恢复](../verification/2026-11-18-student-snapshot-cold/README.md) · [200 至 1000 并发的分组对照](../verification/2026-11-18-student-snapshot-scale/README.md)

## 迁移与启用

新增三个可重复执行的迁移，分别由拥有该表的服务执行：

- Task：`service-task/src/main/resources/db/migration/V20261115_task_publication.sql`
- Lab：`service-lab/src/main/resources/db/migration/V20261115_task_version_binding.sql`
- Execution：`service-execution/src/main/resources/db/migration/V20261115_task_version_binding.sql`

启用时先备份数据库，暂停任务编辑、发布和新运行入口，等待已受理运行结束；执行三个迁移，再切换 Task、Lab、Execution 与前端，验证后恢复入口。不要在新旧 Task 写入实现混用时继续编辑或发布任务。项目当前不自动执行这些迁移。

Task 迁移为当前已发布且未删除的任务生成一次基线快照，不发布草稿。旧进度和旧轨迹的版本保持 `NULL`，因为无法从现在的任务内容可靠推断它们当时对应的教学内容。旧进度首次继续使用时需要显式重置；重置会清除当前草稿、步骤和会话，执行历史仍可查看。发布指针缺失时读取失败，不退回可变草稿。

## 验证

`TaskPublicationPostgresTest` 验证发布隔离、并发幂等、事务回滚、快照不可变、旧任务迁移和空列表清除。Lab/Execution PostgreSQL 用例验证两个模式、排队运行和审计重复投递的版本一致性。

`python scripts/runtime/local_environment.py publication` 使用临时数据库和六个服务发布包，验证发布隔离、进度重置和历史轨迹的版本关联。
