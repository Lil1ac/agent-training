-- 索引任务用文档版本和领取令牌隔离迟到写回。
CREATE TABLE IF NOT EXISTS knowledge_sync_job (
    id UUID PRIMARY KEY,
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('dataset', 'document')),
    source_id VARCHAR(255) NOT NULL,
    dataset_id VARCHAR(255) NOT NULL,
    payload JSONB NOT NULL DEFAULT '{}',
    model_revision BIGINT,
    revision BIGINT NOT NULL DEFAULT 1,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','SYNCING','READY','FAILED','DELETING','DELETED')),
    error TEXT,
    lease_id UUID,
    lease_until TIMESTAMPTZ,
    retry_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (kind, source_id)
);
CREATE INDEX IF NOT EXISTS ix_knowledge_sync_due ON knowledge_sync_job(retry_at)
    WHERE status NOT IN ('READY','DELETED');
CREATE INDEX IF NOT EXISTS ix_knowledge_sync_dataset ON knowledge_sync_job(dataset_id);
