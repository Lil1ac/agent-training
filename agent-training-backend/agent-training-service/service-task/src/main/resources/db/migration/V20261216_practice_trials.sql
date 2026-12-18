-- 试评凭据仅归 Task 所有。已有发布快照不变，下次发布时须核验对应参考图和规则。
ALTER TABLE task_repository ADD COLUMN IF NOT EXISTS practice_trials JSONB NOT NULL DEFAULT '{}'::jsonb;
