-- 作答快照只存题号、标题、起点、公开样例和权重。旧交卷为空，沿用原有交卷语义。
ALTER TABLE lab_workflow_submission ADD COLUMN IF NOT EXISTS practice JSONB;
CREATE INDEX IF NOT EXISTS ix_lab_practice_history
    ON lab_workflow_submission (submitted_at DESC, submitted_run_id) WHERE practice IS NOT NULL;
