-- 工作流 App 池表：用于虚拟多租户，按 app_mode 分类（workflow / advanced-chat），运行前分配、执行后释放
CREATE TABLE IF NOT EXISTS workflow_app_pool (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    app_id VARCHAR(255) NOT NULL,
    app_mode VARCHAR(50) NOT NULL DEFAULT 'workflow',
    status VARCHAR(20) NOT NULL DEFAULT 'idle',
    locked_at TIMESTAMP WITH TIME ZONE,
    locked_by_user_id UUID,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_workflow_app_pool_app_id ON workflow_app_pool(app_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_workflow_app_pool_app_mode_status ON workflow_app_pool(app_mode, status) WHERE deleted = 0;

COMMENT ON TABLE workflow_app_pool IS '工作流 App 池，虚拟多租户：按类型分配空闲 App 执行后释放';
COMMENT ON COLUMN workflow_app_pool.app_id IS 'Dify 工作流 App ID';
COMMENT ON COLUMN workflow_app_pool.app_mode IS 'Dify App 模式：workflow | advanced-chat';
COMMENT ON COLUMN workflow_app_pool.status IS 'idle | busy';
COMMENT ON COLUMN workflow_app_pool.locked_by_user_id IS '当前占用者（便于排查）';
