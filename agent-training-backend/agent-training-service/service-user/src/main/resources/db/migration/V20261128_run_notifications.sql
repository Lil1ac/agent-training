-- 一次归档对本人只有一条通知；重复投递不改变原有已读时间。
CREATE TABLE IF NOT EXISTS user_run_notice (
    trace_id UUID PRIMARY KEY, recipient_id UUID NOT NULL, task_id UUID,
    status VARCHAR(20) NOT NULL, occurred_at TIMESTAMPTZ NOT NULL, read_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS ix_user_notice_list ON user_run_notice(recipient_id,occurred_at DESC,trace_id DESC);
CREATE INDEX IF NOT EXISTS ix_user_notice_unread ON user_run_notice(recipient_id) WHERE read_at IS NULL;
