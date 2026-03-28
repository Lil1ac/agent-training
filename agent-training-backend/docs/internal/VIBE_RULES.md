# Agent 实训系统 AI 指令守则

> 从 `docs/architecture/VIBE_RULES.md` 迁入本目录；面向自动化协作，**非学位论文素材**。

## 1. 架构原则 (不可逾越)

- **物理隔离**：所有 Dify 底层通讯必须留在 `dify-infra-sdk`（及当前仓库内等价的 `agent-training-dify-*-sdk` 模块）。
- **Facade 模式**：业务 Service 禁止直接注入任何 `Manager` 类，必须统一调用 `DifyClient`。
- **认证透明**：业务代码中严禁出现 AuthInfo、Cookie 或 CSRF 的手动传递，必须通过 Feign 拦截器处理。

## 2. 自动化文档同步 (Vibe sync)

- **触发机制**：当用户说「完成」、「同步」或「记录」时，应扫描本次代码变更并更新权威架构文档。
- **建议动作**：
  1. 检查 [architecture/ARCH_PRINCIPLES.md](../architecture/ARCH_PRINCIPLES.md) 是否需反映新共识。
  2. 里程碑级演进可摘要写入 [history/REFACTOR_LOG.md](../history/REFACTOR_LOG.md) **§8**。
  3. 不再使用已删除的 `history/VIBE_PROGRESS.md`。

## 3. 代码风格

- **异常处理**：所有 SDK 调用必须包含异常捕获，并转化为 `ApiResponse` 格式。
- **日志标准**：关键路径必须打印 `log.info`，且必须包含业务 ID（如 AppID 或 UserID）。

## 4. 交互约束

- 在修改代码前，先确认是否符合 [ARCH_PRINCIPLES.md](../architecture/ARCH_PRINCIPLES.md) 的定义。
- 如果用户的指令违背了架构原则，请先进行「风险提示」并建议更好的方案。

## 5. 微服务拆分准则 (Spring Cloud)

- **物理独立**：每个模块必须有独立的 `pom.xml`、启动类和配置文件。
- **共享 SDK**：业务微服务通过统一的 infrastructure SDK 访问 Dify。
- **配置共享**：Dify 认证相关的 Redis Key 必须保持全集群一致，确保 Token 共享。
- **严禁跨模块引用**：禁止 Service 层直接 `@Autowired` 其他 Module 的实现类，必须通过 Feign 接口。
