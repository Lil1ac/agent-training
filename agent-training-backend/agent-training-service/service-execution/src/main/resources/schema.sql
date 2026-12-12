-- 执行追踪表
CREATE TABLE IF NOT EXISTS execution_trace (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID,
    task_id UUID,
    task_version_id UUID,
    workflow_id UUID,
    run_id VARCHAR(255),
    execution_mode VARCHAR(20),
    status VARCHAR(50),
    inputs JSONB,
    outputs JSONB,
    parsed_logs JSONB,
    duration_ms BIGINT,
    conversation_id VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

CREATE INDEX IF NOT EXISTS ix_execution_trace_user_task_created ON execution_trace (user_id, task_id, deleted, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_execution_trace_task_created ON execution_trace (task_id, deleted, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_execution_trace_mode ON execution_trace (execution_mode, deleted);
CREATE INDEX IF NOT EXISTS ix_execution_trace_live_created_id
    ON execution_trace (created_at DESC, id DESC)
    WHERE deleted = 0;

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

-- 与首次归档同事务写入，收到投递确认后删除，历史轨迹不产生新提醒。
CREATE TABLE IF NOT EXISTS execution_notice_outbox (
    trace_id UUID PRIMARY KEY,
    recipient_id UUID NOT NULL,
    task_id UUID,
    status VARCHAR(20) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    available_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_execution_notice_ready ON execution_notice_outbox(available_at,trace_id);
