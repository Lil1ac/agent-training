-- App 池按类型分类：workflow（普通工作流）与 advanced-chat（聊天工作流）
ALTER TABLE workflow_app_pool ADD COLUMN IF NOT EXISTS app_mode VARCHAR(50) NOT NULL DEFAULT 'workflow';

CREATE INDEX IF NOT EXISTS idx_workflow_app_pool_app_mode_status ON workflow_app_pool(app_mode, status) WHERE deleted = 0;

COMMENT ON COLUMN workflow_app_pool.app_mode IS 'Dify App 模式：workflow | advanced-chat';
