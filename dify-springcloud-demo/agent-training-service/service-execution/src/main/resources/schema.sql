
CREATE TABLE IF NOT EXISTS execution_trace (
    id UUID PRIMARY KEY,
    user_id UUID,
    task_id UUID,
    workflow_id UUID,
    standard_state_id UUID,
    run_id VARCHAR(255),
    execution_mode VARCHAR(20),
    status VARCHAR(50),
    inputs JSONB,
    outputs JSONB,
    parsed_logs JSONB,
    duration_ms BIGINT,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

ALTER TABLE execution_trace ADD COLUMN IF NOT EXISTS execution_mode VARCHAR(20);
ALTER TABLE execution_trace ADD COLUMN IF NOT EXISTS standard_state_id UUID;

CREATE INDEX IF NOT EXISTS ix_execution_trace_standard_state_id
    ON execution_trace (standard_state_id);

ALTER TABLE execution_trace ADD COLUMN IF NOT EXISTS feedback VARCHAR(20);
