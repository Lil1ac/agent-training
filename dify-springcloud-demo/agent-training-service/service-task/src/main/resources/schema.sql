DROP TABLE IF EXISTS task_repository;
CREATE TABLE task_repository (
    id UUID PRIMARY KEY,
    name VARCHAR(255),
    description TEXT,
    dify_app_id VARCHAR(255),
    dify_api_key VARCHAR(255),
    task_type VARCHAR(50),
    steps JSONB DEFAULT '[]'::jsonb,
    dify_graph JSONB DEFAULT '{}'::jsonb,
    difficulty VARCHAR(50),
    template_graph JSONB DEFAULT '{}'::jsonb,
    standard_step_protocol JSONB DEFAULT '{}'::jsonb,
    publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    published_at TIMESTAMP WITH TIME ZONE,
    dify_app_name VARCHAR(255),
    dify_app_mode VARCHAR(50),
    dify_graph_updated_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);
