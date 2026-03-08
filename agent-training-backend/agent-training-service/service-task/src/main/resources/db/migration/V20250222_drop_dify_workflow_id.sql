-- 移除任务表版本字段（版本选择功能已下线，SDK 保留供后续使用）
ALTER TABLE task_repository DROP COLUMN IF EXISTS dify_workflow_id;
