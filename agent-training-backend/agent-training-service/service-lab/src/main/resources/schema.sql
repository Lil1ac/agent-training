-- 学生工作流进度表（标准演练与实验台共用，通过 mode 字段区分）
CREATE TABLE IF NOT EXISTS student_workflow (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
    mode VARCHAR(20) DEFAULT 'standard',
    name VARCHAR(255),
    graph_data JSONB DEFAULT '{}'::jsonb,
    completed_steps JSONB DEFAULT '[]'::jsonb,
    current_step_index INTEGER DEFAULT 0,
    protocol_version VARCHAR(32),
    last_run_id VARCHAR(255),
    status VARCHAR(50),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

-- 工作流 App 池表：用于虚拟多租户，按 app_mode 分类（workflow / advanced-chat），运行前分配、执行后释放
CREATE TABLE IF NOT EXISTS workflow_app_pool (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    app_id VARCHAR(255),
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
CREATE INDEX IF NOT EXISTS idx_workflow_app_pool_stale ON workflow_app_pool(app_mode, status, locked_at) WHERE deleted = 0;

-- 每个 user/task/mode 组合唯一，允许同一用户在标准/实验模式各自有一条记录
CREATE UNIQUE INDEX IF NOT EXISTS idx_student_workflow_user_task_mode ON student_workflow(user_id, task_id, mode) WHERE deleted = 0;

-- 工作流 App 池审计表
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
