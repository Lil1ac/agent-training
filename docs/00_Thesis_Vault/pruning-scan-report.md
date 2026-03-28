# 前端依赖冗余扫描（depcheck）

**最近重跑**：2026-03-28（计划「架构计划完成度核对」跟进）

**生成方式**：在 `agent-training-web` 目录执行 `npx depcheck`。

**快照结果**（以命令行输出为准，随依赖变更需重跑）：

## 可能未使用的 dependencies

- `@tsparticles/slim`
- `@tsparticles/vue3`

## 可能被误判的项

- `vue-tsc`：depcheck 常将仅用于构建/类型的包标为 unused；**建议保留**在 `devDependencies`（若迁移需同步改 `package.json` 与 CI）。

## Missing dependencies（depcheck 提示）

- `@codemirror/view`：由 `src/components/workflow/nodes/code/Config.vue` 引用路径触发；若构建通过，可能是间接依赖或需显式加入 `dependencies` 以消除告警。

## 后端 Java

未引入 SpotBugs/UCDetector 流水线。**建议**：在 IDE 中对 `service-lab` 使用「Inspect Code」或未使用声明检查，或对单模块执行 ArchUnit/静态分析后再补一篇报告。
