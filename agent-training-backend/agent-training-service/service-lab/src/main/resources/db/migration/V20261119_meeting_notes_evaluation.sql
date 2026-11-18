-- 判题单与交卷独立，隐藏用例及运行证据不会写入普通学生运行轨迹。
CREATE TABLE IF NOT EXISTS lab_workflow_evaluation (
    submitted_run_id UUID PRIMARY KEY REFERENCES lab_workflow_submission(submitted_run_id),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','RUNNING','PASSED','FAILED','REVIEW_REQUIRED')),
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    claim_token UUID,
    claim_until TIMESTAMPTZ,
    capacity_retries INTEGER NOT NULL DEFAULT 0,
    case_results JSONB NOT NULL DEFAULT '[]'::jsonb,
    total_cases INTEGER,
    reason TEXT,
    reviewer_id UUID,
    review_reason TEXT,
    reviewed_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS ix_lab_meeting_notes_evaluation_ready
    ON lab_workflow_evaluation (available_at, submitted_run_id) WHERE status = 'PENDING';
