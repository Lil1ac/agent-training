-- 为 App 池槽位添加名称字段，自动生成如 App-workflow-pool-1

ALTER TABLE workflow_app_pool ADD COLUMN IF NOT EXISTS name VARCHAR(255);

CREATE INDEX IF NOT EXISTS idx_workflow_app_pool_name ON workflow_app_pool(name) WHERE name IS NOT NULL;

COMMENT ON COLUMN workflow_app_pool.name IS 'Auto-generated app name like App-workflow-pool-1';