# ADR-002: 工作流执行采用 Sync-Before-Run 策略

**状态**: 已采纳
**日期**: 2025-12（首次实施），2026-02（更新双模式语义）
**领域**: 工作流保存与执行

## 背景

旧架构中，后端尝试 `mergeWorkflow`（合并前端提交的增量数据与后端模板），导致：
1. JSON 合并逻辑复杂易出错
2. Dify DSL 深层结构（`model`、`prompt_template`、`features`）在合并中丢失
3. Controller 层包含大量业务逻辑

## 决策

### 保存：全量透传（Pass-Through）
前端是工作流 JSON 的唯一真实数据源。后端不解析、不合并，直接存入 PostgreSQL `jsonb`。

### 执行：Sync-Before-Run
仅在用户点击运行时才同步到 Dify：
1. 从 Dify 获取当前 App 的最新 Draft Hash
2. 将 Hash 注入本地工作流 JSON
3. 调用 `update-draft` API 将本地 JSON 推送到 Dify
4. 同步成功后调用 `run` API 执行

### 双模式统一
两种实训模式（EXPERIMENT / STANDARD）均使用动态工作流 + App Pool + Sync-Before-Run。区别仅在于 STANDARD 模式增加了 Step Protocol 约束和步骤状态机。

## 理由

1. **数据完整性**: 不做合并就不会丢数据。Dify DSL 结构复杂且持续演进，前端直接构建完整的 DSL JSON 比后端维护合并逻辑更可靠。
2. **执行即时性**: Sync-Before-Run 确保 Dify 侧执行的永远是学生最新编辑的内容，不存在"保存了但未同步"的中间态。
3. **简化分层**: Controller → Service → Repository 严格分层。Service 返回 DTO，不返回 Entity。
4. **避免双写一致性**: 不是在保存时同步（每次编辑都触发 Dify API），而是在执行时同步（按需），减少了不必要的 Dify API 调用。

## 后果

- 每次运行前有额外的 Dify API 调用（获取 Hash + 同步 Draft）
- Draft Hash 获取失败时需要优雅降级（尝试无 Hash 同步）
- 前端必须构建完整的 Dify DSL JSON（不能只提交增量）
- 后端不感知 DSL 语义，无法做服务端校验
