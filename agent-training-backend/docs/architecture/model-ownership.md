# 平台模型管理归资源服务

模型目录、供应商配置、AES-GCM 凭据、默认模型和模型副本同步统一由现有 `service-dify-admin` 持有。Lab 保留教学进度、运行编排与 Dify 引擎调用，不再读取模型配置表或持有模型加密密钥。微服务数量不变。

## 接口与依赖

前端使用 `/agent/api/models/catalog/**` 和 `/agent/api/models/providers/**`。网关同时保留 `/agent/api/lab/model-catalog/**`、`/agent/api/lab/model-providers/**`，并在通用 Lab 路由之前转发到资源服务；直接请求旧 Lab 端口不再提供模型接口。

模型读取要求有效访问令牌，供应商管理及默认模型修改要求管理员。`/internal/models/{type}/{id}` 仍使用原 `PlatformModelClient` 契约，只返回不含凭据的模型绑定；Feign 服务名改为 `agent-service-dify-admin`。知识库服务在资源服务内注入此契约的本地实现，不注册同名 Feign 代理，不更改知识库同步业务。

教师生成实训任务时，Task 通过 `/internal/models/llm/default` 或 `/internal/models/llm/selection/{id}` 解析可用的模型绑定，再调用 Lab 的内部任务生成入口。Lab 用固定的工作流调用 Dify，读取成功终态中的教学配方。模型凭据留在已同步的运行端，生成调用不创建学生进度或学生运行单。Task 负责调用 Skill、校验任务配置及后续草稿保存。

## 数据与切换

`workflow_model_default`、`platform_model_provider`、`platform_model_credential`、`platform_workflow_model` 四张表归资源服务。仍使用现有平台专用数据库和原表名，ID、密文、修订号、运行副本映射及租约不重写。

1. 备份数据库与原 `MODEL_CREDENTIAL_ENCRYPTION_KEY`，停止旧 Lab 的模型同步并等待在途调用结束。不要让新旧同步器同时运行；遗留租约会按原期限释放，不强制清除。
2. 用维护账号执行资源服务的 `V20261116_model_ownership.sql`。它为缺失表补建结构，已有记录保持原样，可重复执行。Lab 的旧模型迁移保留作为历史升级记录，新库以各服务当前 `schema.sql` 初始化。
3. 将**原值** `MODEL_CREDENTIAL_ENCRYPTION_KEY` 注入资源服务，同时注入 `DIFY_SNAPSHOT_RUNTIME_URL/TOKEN`。Lab 仍需要运行端 URL/token，但不再需要模型加密密钥。改用 `models.*` 配置前缀；原 `workflow.models.*` 自定义配置需相应迁移。
4. 已启用独立账号的环境，按照 [数据库隔离说明](../../../scripts/database/README.md) 重新 apply/check，撤销 Lab 对四张表的权限并授予资源账号。不能仅改服务代码而保留错误的表授权。
5. 对受影响模块做干净构建（或使用全新构建目录），移除旧 Lab 模型 class；配套更新资源服务、Lab、网关和前端。验证管理员配置、学生模型列表、知识库模型绑定以及实际 Dify 模型同步与运行。

回退需先停止新同步器，恢复上一版服务及网关，使用上一版权限清单重新授权，并把同一加密密钥还原到旧 Lab 进程。表和密文无需复制回填。避免只回滚某一个服务造成接口或权限不匹配。

本次代码迁移不自动切换日常环境，也不增加知识库健康检查、同步状态机或新的 Dify 解耦功能。

## 自动验收

在干净的后端源码副本中构建，避免旧 Lab 的已删除 class 残留。运行 `python scripts/database/verify_isolation.py --model-ownership --backend <后端副本目录>`：自动创建临时 PostgreSQL，验证模型表新归属和跨服务权限，执行六项模型数据库测试，并使用真实受限账号启动完整资源服务，验证本地契约注入、新旧 HTTP 路径及内部服务令牌。测试不连接日常 Dify，不代替环境切换后的真实模型同步验收。
