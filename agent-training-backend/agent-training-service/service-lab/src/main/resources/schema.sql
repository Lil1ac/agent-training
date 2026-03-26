-- 学生工作流进度表（标准演练与实验台共用）。迁移脚本见 db/migration/
CREATE TABLE IF NOT EXISTS student_workflow (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
    name VARCHAR(255),
    graph_data JSONB,
    completed_steps JSONB,
    current_step_index INT,
    protocol_version VARCHAR(32),
    last_run_id VARCHAR(255),
    status VARCHAR(50),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

COMMENT ON TABLE student_workflow IS '学生工作流进度（标准演练与实验台共用）';
