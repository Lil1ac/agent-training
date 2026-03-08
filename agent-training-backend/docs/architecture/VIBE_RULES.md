# Agent 实训系统 AI 指令守则

## 1. 架构原则 (不可逾越)
- **物理隔离**：所有 Dify 底层通讯必须留在 `dify-infra-sdk`。
- **Facade 模式**：业务 Service 禁止直接注入任何 `Manager` 类，必须统一调用 `DifyClient`。
- **认证透明**：业务代码中严禁出现 AuthInfo、Cookie 或 CSRF 的手动传递，必须通过 Feign 拦截器处理。

## 2. 自动化文档同步 (Vibe sync)
- **触发机制**：当用户说“完成”、“同步”或“记录”时，必须执行以下动作。
- **强制动作**：
    1. 自动扫描本次对话的所有代码变更。
    2. 自动打开 `docs/history/VIBE_PROGRESS.md`，在文件末尾追加本次变更日志。
    3. 自动检查 `docs/architecture/ARCH_PRINCIPLES.md`，如果有新架构共识，立即更新。
    4. **无需询问用户**，直接生成这些文档的修改并展示在 Composer 中。

## 3. 代码风格
- **异常处理**：所有 SDK 调用必须包含异常捕获，并转化为 `ApiResponse` 格式。
- **日志标准**：关键路径必须打印 `log.info`，且必须包含业务 ID（如 AppID 或 UserID）。

## 4. 交互约束
- 在修改代码前，先确认是否符合 `docs/architecture/ARCH_PRINCIPLES.md` 的定义。
- 如果用户的指令违背了架构原则，请先进行“风险提示”并建议更好的方案。

## 5. 微服务拆分准则 (Spring Cloud)
- **物理独立**：每个模块必须有独立的 `pom.xml`、启动类和配置文件。
- **共享 SDK**：所有业务微服务统一依赖 `dify-infra-sdk`。
- **配置共享**：Dify 认证相关的 Redis Key 必须保持全集群一致，确保 Token 共享。
- **严禁跨模块引用**：禁止 Service 层直接 `@Autowired` 其他 Module 的实现类，必须通过 Feign 接口。