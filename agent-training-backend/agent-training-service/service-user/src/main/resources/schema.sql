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