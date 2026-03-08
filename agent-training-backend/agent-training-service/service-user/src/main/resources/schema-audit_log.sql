-- 审计日志表（教师端操作审计）。在 agent_training_demo 库执行。
CREATE TABLE IF NOT EXISTS audit_log (
    id BIGSERIAL PRIMARY KEY,
    operator_id UUID,
    action VARCHAR(64),
    target_id VARCHAR(255),
    summary VARCHAR(512),
    ip VARCHAR(64),
    created_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_audit_log_operator ON audit_log(operator_id);
CREATE INDEX IF NOT EXISTS idx_audit_log_action ON audit_log(action);
CREATE INDEX IF NOT EXISTS idx_audit_log_created_at ON audit_log(created_at);
