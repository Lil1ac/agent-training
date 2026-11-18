-- 历史记录不回填；首次重置绑定当前发布版本。各服务仅维护自己的表。
BEGIN;
ALTER TABLE execution_trace ADD COLUMN IF NOT EXISTS task_version_id UUID;
COMMIT;
