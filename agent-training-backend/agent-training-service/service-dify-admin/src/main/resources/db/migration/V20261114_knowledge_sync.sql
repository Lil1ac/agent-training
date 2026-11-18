-- 资料和原件仍使用现有表；运行副本与后台任务单独记录，旧资源不需要改写 ID。
CREATE TABLE IF NOT EXISTS knowledge_sync_job (
    id UUID PRIMARY KEY,
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('dataset', 'document')),
    source_id VARCHAR(255) NOT NULL,
    dataset_id VARCHAR(255) NOT NULL,
    payload JSONB NOT NULL DEFAULT '{}',
    runtime_id VARCHAR(255),
    revision BIGINT NOT NULL DEFAULT 1,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','SYNCING','INDEXING','READY','FAILED','DELETING','DELETED')),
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
