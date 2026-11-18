BEGIN;
-- 隐藏用例与可下发的任务数据分列，历史发布版本默认关闭判题。
ALTER TABLE task_repository ADD COLUMN IF NOT EXISTS meeting_notes_grading JSONB;
ALTER TABLE task_publication ADD COLUMN IF NOT EXISTS meeting_notes_grading JSONB;
COMMIT;
