CREATE TABLE IF NOT EXISTS workflow_app_pool_audit (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    app_id VARCHAR(255) NOT NULL,
    app_mode VARCHAR(50) NOT NULL,
    action VARCHAR(50) NOT NULL,
    operator_user_id UUID,
    reason TEXT,
    before_status VARCHAR(20),
    after_status VARCHAR(20),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_workflow_app_pool_audit_created_at ON workflow_app_pool_audit(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_workflow_app_pool_audit_app_mode ON workflow_app_pool_audit(app_mode);
