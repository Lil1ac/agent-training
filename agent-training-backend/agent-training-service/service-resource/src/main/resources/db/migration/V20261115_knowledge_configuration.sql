-- 配置变更触发整库重建。
CREATE TABLE IF NOT EXISTS knowledge_dataset_configuration (
    dataset_id VARCHAR(255) PRIMARY KEY,
    configuration JSONB NOT NULL,
    generation BIGINT NOT NULL DEFAULT 1 CHECK (generation > 0),
    rebuilding BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
