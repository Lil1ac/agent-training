-- 独立隐藏用例只在自动判题期间持有明细；整卷仍保存按用例编号排列的最终证据。
CREATE TABLE IF NOT EXISTS lab_workflow_evaluation_case (
    submitted_run_id UUID NOT NULL REFERENCES lab_workflow_evaluation(submitted_run_id) ON DELETE CASCADE,
    case_index INTEGER NOT NULL CHECK (case_index >= 0),
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','RUNNING','DONE','ERROR')),
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    claim_token UUID,
    prepared_token UUID,
    claim_until TIMESTAMPTZ,
    capacity_retries INTEGER NOT NULL DEFAULT 0,
    result JSONB,
    error_reason TEXT,
    PRIMARY KEY (submitted_run_id, case_index)
);
CREATE INDEX IF NOT EXISTS ix_lab_evaluation_case_running
    ON lab_workflow_evaluation_case(claim_until) WHERE status='RUNNING';
CREATE INDEX IF NOT EXISTS ix_lab_evaluation_parallel_ready
    ON lab_workflow_evaluation(available_at, submitted_run_id) WHERE status IN ('PENDING','RUNNING');
