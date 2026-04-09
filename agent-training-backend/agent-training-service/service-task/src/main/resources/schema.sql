-- 任务仓库表
CREATE TABLE IF NOT EXISTS task_repository (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255),
    description TEXT,
    dify_app_id VARCHAR(255),
    dify_api_key VARCHAR(255),
    template_graph JSONB DEFAULT '{}'::jsonb,
    task_type VARCHAR(50),
    standard_step_protocol JSONB DEFAULT '{}'::jsonb,
    difficulty VARCHAR(50),
    tags VARCHAR(255),
    sort_order INTEGER DEFAULT 0,
    dify_graph JSONB DEFAULT '{}'::jsonb,
    publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    published_at TIMESTAMP WITH TIME ZONE,
    dify_app_name VARCHAR(255),
    dify_app_mode VARCHAR(50),
    dify_graph_updated_at TIMESTAMP WITH TIME ZONE,
    test_cases JSONB DEFAULT '[]'::jsonb,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);