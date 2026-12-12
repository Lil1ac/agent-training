-- 用户表
CREATE TABLE IF NOT EXISTS users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username VARCHAR(255) NOT NULL UNIQUE,
    password VARCHAR(255),  -- SSO federated users may have null password
    email VARCHAR(255),
    avatar VARCHAR(255),
    role VARCHAR(50) DEFAULT 'USER',
    external_id VARCHAR(255),  -- External SSO user ID (e.g. shui_shan user id)
    external_type VARCHAR(50) DEFAULT 'shui_shan',  -- SSO provider type
    external_info JSONB,  -- Raw SSO user info JSON from provider
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_users_external_id ON users(external_id) WHERE external_id IS NOT NULL;

-- 审计日志表（教师端操作审计）
CREATE TABLE IF NOT EXISTS audit_log (
    id BIGSERIAL PRIMARY KEY,
    operator_id UUID,
    action VARCHAR(64),
    target_id VARCHAR(255),
    summary VARCHAR(512),
    ip VARCHAR(64),
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_audit_log_operator ON audit_log(operator_id);
CREATE INDEX IF NOT EXISTS idx_audit_log_action ON audit_log(action);
CREATE INDEX IF NOT EXISTS idx_audit_log_created_at ON audit_log(created_at);
-- 一次归档对本人只有一条通知；重复投递不改变原有已读时间。
CREATE TABLE IF NOT EXISTS user_run_notice (
    trace_id UUID PRIMARY KEY, recipient_id UUID NOT NULL, task_id UUID,
    status VARCHAR(20) NOT NULL, occurred_at TIMESTAMPTZ NOT NULL, read_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS ix_user_notice_list ON user_run_notice(recipient_id,occurred_at DESC,trace_id DESC);
CREATE INDEX IF NOT EXISTS ix_user_notice_unread ON user_run_notice(recipient_id) WHERE read_at IS NULL;

CREATE TABLE IF NOT EXISTS user_submission_notice (
    event_id UUID NOT NULL, recipient_id UUID NOT NULL, submitted_run_id UUID NOT NULL,
    task_id UUID NOT NULL, exam_id UUID, kind VARCHAR(24) NOT NULL, verdict VARCHAR(10),
    reviewed BOOLEAN NOT NULL, occurred_at TIMESTAMPTZ NOT NULL, read_at TIMESTAMPTZ,
    PRIMARY KEY (event_id,recipient_id)
);
CREATE INDEX IF NOT EXISTS ix_user_submission_notice_list
    ON user_submission_notice(recipient_id,occurred_at DESC,event_id DESC);
CREATE INDEX IF NOT EXISTS ix_user_submission_notice_unread ON user_submission_notice(recipient_id) WHERE read_at IS NULL;
