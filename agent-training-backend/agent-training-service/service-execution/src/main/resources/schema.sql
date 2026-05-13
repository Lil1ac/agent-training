-- 执行追踪表
CREATE TABLE IF NOT EXISTS execution_trace (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID,
    task_id UUID,
    workflow_id UUID,
    run_id VARCHAR(255),
    execution_mode VARCHAR(20),
    status VARCHAR(50),
    inputs JSONB,
    outputs JSONB,
    parsed_logs JSONB,
    duration_ms BIGINT,
    feedback VARCHAR(20),
    bad_case_tag VARCHAR(50),
    comparison_group_id UUID,
    conversation_id VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

CREATE INDEX IF NOT EXISTS ix_execution_trace_comparison ON execution_trace (comparison_group_id);
CREATE INDEX IF NOT EXISTS ix_execution_trace_user_task_created ON execution_trace (user_id, task_id, deleted, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_execution_trace_task_created ON execution_trace (task_id, deleted, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_execution_trace_mode ON execution_trace (execution_mode, deleted);
CREATE INDEX IF NOT EXISTS ix_execution_trace_feedback ON execution_trace (feedback, deleted);
CREATE INDEX IF NOT EXISTS ix_execution_trace_bad_case ON execution_trace (bad_case_tag, deleted);

-- 执行快照表
CREATE TABLE IF NOT EXISTS execution_snapshot (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    execution_trace_id UUID NOT NULL,
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
    node_id VARCHAR(255) NOT NULL,
    node_index INTEGER NOT NULL,
    snapshot_data JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS ix_execution_snapshot_trace ON execution_snapshot (execution_trace_id, node_index);
