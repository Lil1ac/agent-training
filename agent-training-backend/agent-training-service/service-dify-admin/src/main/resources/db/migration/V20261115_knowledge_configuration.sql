-- 新项目只管理平台创建的资料，不迁入历史 Dify 记录。
CREATE TABLE IF NOT EXISTS knowledge_dataset_configuration (
    dataset_id VARCHAR(255) PRIMARY KEY,
    configuration JSONB NOT NULL,
    generation BIGINT NOT NULL DEFAULT 1 CHECK (generation > 0),
    rebuilding BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
