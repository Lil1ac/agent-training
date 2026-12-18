-- 重置后的进度 ID 不变，禁止重新选择重置前的图作基线。
ALTER TABLE student_workflow ADD COLUMN IF NOT EXISTS replay_floor BIGINT NOT NULL DEFAULT 0;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS base_run_id UUID;
CREATE INDEX IF NOT EXISTS ix_lab_active_replay ON lab_workflow_run(base_run_id)
    WHERE base_run_id IS NOT NULL AND status IN ('QUEUED','CLAIMED','RUNNING');
