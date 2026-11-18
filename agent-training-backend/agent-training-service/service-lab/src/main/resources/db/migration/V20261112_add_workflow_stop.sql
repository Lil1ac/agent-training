-- 先持久化停止意图，再投递控制命令；状态仍以 Dify 终态为准。
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS stop_requested_at TIMESTAMPTZ;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS stop_dispatched_at TIMESTAMPTZ;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS stop_next_at TIMESTAMPTZ;
CREATE INDEX IF NOT EXISTS ix_lab_workflow_run_stop
    ON lab_workflow_run (stop_next_at) WHERE stop_next_at IS NOT NULL AND terminal_event IS NULL;
