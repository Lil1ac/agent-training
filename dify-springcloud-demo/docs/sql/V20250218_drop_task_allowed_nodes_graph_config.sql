-- 移除任务表已废弃字段：allowed_nodes、graph_config
-- 权限改由 STANDARD 步骤协议（standard_step_protocol）按节点/边 ID 控制，不再使用任务级配置。
-- 执行前请备份数据库。PostgreSQL 示例：

-- 1. 删除两列（若表名为 task_repository）
ALTER TABLE task_repository DROP COLUMN IF EXISTS allowed_nodes;
ALTER TABLE task_repository DROP COLUMN IF EXISTS graph_config;
