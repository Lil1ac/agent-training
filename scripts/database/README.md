# 服务数据库账号隔离

保持五个业务服务和现有 PostgreSQL 库、`public` 表结构，通过独立登录账号约束数据访问。脚本不迁移业务表、不改知识库同步逻辑、不读取根目录 `.env`，也不自动连接日常环境。

| 服务 | 运行账号 | 数据归属 |
| --- | --- | --- |
| service-user | agent_user | users、audit_log、个人收件箱 |
| service-task | agent_task | 学习任务、发布快照、公开测试定义与题目、历史访问名单、题库后台出题与试评任务 |
| service-lab | agent_lab | 学生进度、运行单、交卷记录、队列、考场成绩和变更事件 |
| service-execution | agent_execution | execution_trace、execution_snapshot、待投递的归档通知 |
| service-resource | agent_resource | 知识库归属、原件、配置、索引任务、分段及临时附件 |

完整表清单只有一份：[ownership.json](ownership.json)。Gateway 不需要数据库账号。跨服务数据通过已有 `/internal/**` 契约读取；账号隔离不替代用户、角色及资源拥有者授权。

## 权限规则

- 运行账号是非所有者、无角色成员关系的普通账号，仅能对本服务表执行 SELECT、INSERT、UPDATE、DELETE，不得 TRUNCATE、DDL、授权或切换到其他角色。
- `task_publication`、`lab_workflow_submission` 和 `lab_evaluation_answer` 仅允许所属服务 SELECT、INSERT。评分材料属于 Lab，教师补评复用同一份材料。串行号/identity 序列仅授予所属服务 USAGE，允许生成新编号。
- `lab_knowledge_trial` 只授权 Lab 管理。它保存独立试验的临时检索片段和试答，过期后清理，禁止用它替代正式评分材料。新增两张 Lab 表后都要重新执行授权和核验。
- `agent_resource` 独占 `workflow_attachment` 和 `workflow_attachment_cleanup`，原件和投影按[文件存储与混合检索](../../docs/ops/文件存储与混合检索.md)做增量升级。建扩展和索引由维护账号完成，服务不需要建表权限。
- 安装 pgvector 0.8+ 后重新执行 `apply` 和 `check`。脚本按扩展归属、所有者和完整签名检查向量输入、维度校验和余弦距离三个函数。只给分段表所属账号这三项执行权，保留对未知函数及提权函数的拦截。没有向量列的普通 PostgreSQL 库跳过该步骤。
- 资源服务通过[原生分段迁移](../../agent-training-backend/agent-training-service/service-resource/src/main/resources/db/migration/V20261214_native_segments.sql)保存检索索引。仅 `agent_resource` 可以读写 `knowledge_native_segment`，Lab 按资料权限和修订通过内部接口检索。升级后需再次授权及核验。
- Lab 在 `lab_workflow_run` 与 `lab_run_queue_event` 保存领取信息、资源版本与节点检查点。试验的 `node_log` 在试验结束后清空。禁止给 Task 增加读取 Lab 事件的权限。
- 移除 PUBLIC 及运行账号的历史表级、列级、序列和应用函数授权，再按清单授权。清除 PUBLIC 的数据库 CREATE/TEMPORARY 与 public schema 的 CREATE。
- 维护账号继续拥有对象并负责结构迁移。清理维护者及既有对象创建者的宽泛默认授权，新表、序列和函数默认不向运行账号开放；迁移新增表后必须更新清单并重新 apply/check。
- 未知表、视图、schema、应用函数、无归属序列、已有高权/所有者/角色成员账号会导致拒绝。先审查并更新归属策略，不自动接管或删除未知对象。
- `apply` 在同一事务内执行检查、角色创建、收权、授权及最终核验，失败整体回滚。重复运行不改密码、不禁用已有账号。首次创建为 NOLOGIN，设置密码后才启用。
- 若旧账号曾把权限转授给其他角色，REVOKE 的依赖检查可能拒绝操作；先审查授权链再处理，脚本不使用 CASCADE 自动影响其他账号。

这里针对平台专用数据库，不适合混有其他应用表的库。角色是 PostgreSQL 集群级对象：同一集群多套平台环境应使用各自集群，不能把同名角色复用到权限范围不同的环境。其他数据库的授权仍需由维护人员审计。

## 预览与切换

1. 先预览，无需数据库：

   ```powershell
   python scripts/database/service_roles.py plan
   ```

2. 在维护窗口备份数据库和角色权限（`pg_dump`、`pg_dumpall --roles-only`），按当前发布版本完成五个服务的结构迁移。清单包括任务发布版本、运行队列和知识库配置表；缺少时脚本直接拒绝，**不会替其他开发会话执行迁移**。等待在途运行结束，暂停写入。

3. 使用维护超级用户显式选择平台数据库执行。需要 Python 3 和 `psql`，密码使用交互/PGPASSFILE，不放命令行：

   ```powershell
   python scripts/database/service_roles.py apply --host 127.0.0.1 --port 5434 --database agent_training_demo --admin-user <维护账号>
   ```

   PostgreSQL 在 Docker 内时，可使用指定容器的本地维护连接：

   ```powershell
   python scripts/database/service_roles.py apply --container <平台PostgreSQL容器> --database agent_training_demo --admin-user <维护账号>
   ```

4. 用维护账号进入交互式 `psql`，依次为五个运行账号设置不同的随机密码并启用登录。`\password` 在客户端处理密码，避免把明文写入 SQL 历史：

   ```text
   \password agent_user
   \password agent_task
   \password agent_lab
   \password agent_execution
   \password agent_resource
   ALTER ROLE agent_user LOGIN;
   ALTER ROLE agent_task LOGIN;
   ALTER ROLE agent_lab LOGIN;
   ALTER ROLE agent_execution LOGIN;
   ALTER ROLE agent_resource LOGIN;
   ```

5. 每个服务使用自己的环境文件，参考 [runtime.env.example](runtime.env.example)，按表替换账号和密码。启用 `SPRING_PROFILES_ACTIVE=prod,db-isolated`（本地隔离环境用 `dev,db-isolated`），关闭 SQL 自动初始化。**每个 Java 进程只注入一个服务的数据库密码**，不再加载含共享管理账号的根目录 `.env`。先备份 Nacos 共享配置，将 `spring.datasource.url`、`username`、`password` 分别改为 `${SPRING_DATASOURCE_URL}`、`${SPRING_DATASOURCE_USERNAME}`、`${SPRING_DATASOURCE_PASSWORD}`，保留其他配置。旧的字面量数据源配置可能优先于进程环境变量，不能假设注入环境变量就完成了切换。

   `db-isolated` 会在 Spring 初始化时检查实际连接身份、角色属性、角色成员关系、对象所有权与 DDL 权限。共享账号或其他服务账号即使通过 Nacos/环境变量覆盖配置，也不能通过启动检查。未启用该 profile 的旧开发环境行为不变；上线验收必须确认 profile 实际启用。

6. 执行 `check`（参数同 apply），再启动五个服务并验证登录、发布任务、保存连线、运行审计及统计。检查 `pg_stat_activity.usename`，确认连接分别使用五个受限账号，且业务进程没有管理账号连接。`check` 校验授权，不代替密码登录和 HTTP 业务验收。

   ```powershell
   python scripts/database/service_roles.py check --container <平台PostgreSQL容器> --database agent_training_demo --admin-user <维护账号>
   ```

## 结构升级及回退

本轮存量库执行 [Lab 增量试跑](../../agent-training-backend/agent-training-service/service-lab/src/main/resources/db/migration/V20261215_incremental_run.sql)。`lab_workflow_run`、`student_workflow` 仍由 Lab 管理。新库使用各服务的 `schema.sql`。

模型配额由 [Redis 统一维护](../../docs/ops/生产环境部署说明.md#模型额度切换)。新库无需配额表，旧库如有 `public.model_quota_call` 和 `public.model_quota_hour` 两张普通表，可原样留档。停掉旧版 Resource 后重新运行 `apply` 和 `check`。前者撤销 PUBLIC 和服务账号的历史表级、列级权限，后者核验所有运行账号均无法访问。脚本不会删除记录或把历史用量导入 Redis。

Agent 题库需要使用维护账号执行 [Lab 题库提交快照迁移](../../agent-training-backend/agent-training-service/service-lab/src/main/resources/db/migration/V20261216_practice.sql)。迁移为已有的 `lab_workflow_submission` 增加可空的 `practice` JSONB 列和部分索引，表归属依旧为 Lab。新库的 `schema.sql` 已包含这些字段，原有交卷无需填入题库数据。

同版题库的完整顺序见[已有数据库升级](../../docs/guides/Agent题库自动出题与试评.md#已有数据库升级)。Task 的试评凭据保存在 `task_repository.practice_trials`，私有出题进度保存在 `practice_authoring_job`，仅给 `agent_task` 运行角色授权。Lab 的个人草稿与收藏表为 `lab_practice_draft`、`lab_practice_favorite`，Resource 的教学资料表为 `resource_practice_entry`。这些表按各自归属授权。公开数据服务与教师维护条目的区别见[题库实时判题与独立实验](../../docs/guides/题库实时判题与独立实验.md)。

后续迁移必须使用维护账号，不能给运行账号临时升权。执行迁移后更新归属清单并重新 apply/check；两步都成功才恢复业务流量。新函数默认没有 PUBLIC EXECUTE，新增需要业务直接调用的函数时必须单独审查并声明授权。

本改动不移动表、不改业务数据或原账号密码。切换失败时停下使用新账号的业务进程，恢复之前各进程的数据源及 profile 配置，再验证业务。不要为回退给受限账号加超级用户，也不要直接删除数据库或共享管理账号。需要恢复原 ACL 时使用维护前的备份并审查范围；恢复旧共享账号意味着暂时放弃数据库层服务隔离。

## 隔离回归

```powershell
python scripts/database/verify_isolation.py
```

脚本创建 PostgreSQL 15 临时容器，使用五份当前 schema，验证真实密码登录、所有服务之间的跨表 SQL 拒绝、所属表写入、触发器、行锁、发布快照、序列、DDL、提权、历史 ACL 泄漏与默认权限，随后跑 Spring 启动门禁测试。容器在 finally 中删除，密码只保存在进程内存；报告和 Maven 日志在 `.cache/database-isolation/`。测试不修改日常数据库。

权限细节依据 PostgreSQL 15 的 [Privileges](https://www.postgresql.org/docs/15/ddl-priv.html) 和 [ALTER DEFAULT PRIVILEGES](https://www.postgresql.org/docs/15/sql-alterdefaultprivileges.html)：对象所有者固有的 DDL 能力不能靠普通 REVOKE 去掉；全局和 schema 默认授权需要分别处理。
