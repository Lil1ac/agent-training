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
