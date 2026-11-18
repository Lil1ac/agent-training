-- 平台正文与分段主数据。运行副本重建不能覆盖已经确认的版本。
CREATE TABLE IF NOT EXISTS knowledge_document_content (
    document_id VARCHAR(255) PRIMARY KEY,
    dataset_id VARCHAR(255) NOT NULL,
    content JSONB NOT NULL,
    revision BIGINT NOT NULL DEFAULT 1 CHECK (revision > 0),
    edited BOOLEAN NOT NULL DEFAULT false,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_knowledge_content_dataset ON knowledge_document_content(dataset_id);
