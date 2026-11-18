-- 同库归属迁移：保留所有 ID、密文和同步版本；只补齐新环境缺失的表。
-- 平台默认模型与加密凭据统一由资源服务持有。
CREATE TABLE IF NOT EXISTS workflow_model_default (
    model_type VARCHAR(16) PRIMARY KEY CHECK (model_type IN ('llm', 'rerank')),
    provider TEXT NOT NULL,
    model TEXT NOT NULL
);

-- 平台持有配置和加密凭据；Dify ID 只作为可重建运行副本的映射。
CREATE TABLE IF NOT EXISTS platform_model_provider (
    id UUID PRIMARY KEY,
    provider TEXT NOT NULL UNIQUE,
    definition JSONB NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    synced_revision BIGINT NOT NULL DEFAULT 0,
    sync_status VARCHAR(16) NOT NULL DEFAULT 'UNMANAGED'
        CHECK (sync_status IN ('UNMANAGED', 'PENDING', 'SYNCED', 'FAILED')),
    sync_error TEXT,
    lease_id UUID,
    lease_until TIMESTAMPTZ,
    retry_after TIMESTAMPTZ,
    synced_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS platform_model_credential (
    id UUID PRIMARY KEY,
    provider_id UUID NOT NULL REFERENCES platform_model_provider(id),
    name VARCHAR(30) NOT NULL,
    model_type VARCHAR(24) NOT NULL DEFAULT '',
    model_name VARCHAR(255) NOT NULL DEFAULT '',
    encrypted_credentials TEXT,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((model_type = '' AND model_name = '') OR (model_type <> '' AND model_name <> '')),
    CHECK (deleted OR encrypted_credentials IS NOT NULL)
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_platform_model_active_credential
    ON platform_model_credential(provider_id, model_type, model_name) WHERE active AND NOT deleted;
CREATE UNIQUE INDEX IF NOT EXISTS idx_platform_model_credential_name
    ON platform_model_credential(provider_id, model_type, model_name, name) WHERE NOT deleted;

CREATE TABLE IF NOT EXISTS platform_workflow_model (
    id UUID PRIMARY KEY,
    provider_id UUID NOT NULL REFERENCES platform_model_provider(id),
    model_type VARCHAR(24) NOT NULL,
    model TEXT NOT NULL,
    definition JSONB NOT NULL,
    managed BOOLEAN NOT NULL DEFAULT FALSE,
    available BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE(provider_id, model_type, model)
);
