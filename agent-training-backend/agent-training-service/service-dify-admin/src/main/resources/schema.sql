-- gen_random_uuid 用于数据库默认主键；业务代码也会主动生成 UUID，避免扩展缺失时插入失败。
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 学生 Dataset 归属表：记录平台用户与 Dify dataset 的映射，避免学生看到或操作他人资料集。
CREATE TABLE IF NOT EXISTS student_dataset (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    dataset_id VARCHAR(255) NOT NULL,
    dataset_name VARCHAR(255) NOT NULL,
    description TEXT,
    source_task_id UUID,
    visibility VARCHAR(32) NOT NULL DEFAULT 'PRIVATE',
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_student_dataset_dataset_id ON student_dataset(dataset_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_student_dataset_user_task ON student_dataset(user_id, source_task_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_student_dataset_visibility ON student_dataset(visibility) WHERE deleted = 0;

-- 学生 Dataset 文档上传记录：保存 Dify document 与 batch，供索引状态轮询和教师回看。
CREATE TABLE IF NOT EXISTS student_dataset_document (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    dataset_id VARCHAR(255) NOT NULL,
    document_id VARCHAR(255),
    batch VARCHAR(255),
    file_name VARCHAR(512) NOT NULL,
    indexing_status VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_student_dataset_document_dataset ON student_dataset_document(dataset_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_student_dataset_document_user_batch ON student_dataset_document(user_id, dataset_id, batch) WHERE deleted = 0;

-- 平台持有知识库原件，Dify ID 继续关联既有分段、索引和工作流。
CREATE TABLE IF NOT EXISTS knowledge_document_archive (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    dataset_id VARCHAR(255) NOT NULL,
    document_id VARCHAR(255) NOT NULL,
    file_name TEXT NOT NULL,
    source_type VARCHAR(64) NOT NULL,
    archive_status VARCHAR(24) NOT NULL CHECK (archive_status IN ('stored', 'external_source', 'missing_source', 'over_limit')),
    mime_type TEXT,
    content_size BIGINT,
    sha256 CHAR(64),
    original_content BYTEA,
    archived_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at TIMESTAMPTZ,
    UNIQUE (dataset_id, document_id)
);

CREATE INDEX IF NOT EXISTS idx_knowledge_document_archive_time
    ON knowledge_document_archive(archived_at DESC, id) WHERE deleted_at IS NULL;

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

-- 新项目只管理平台创建的资料，不迁入历史 Dify 记录。
CREATE TABLE IF NOT EXISTS knowledge_dataset_configuration (
    dataset_id VARCHAR(255) PRIMARY KEY,
    configuration JSONB NOT NULL,
    generation BIGINT NOT NULL DEFAULT 1 CHECK (generation > 0),
    rebuilding BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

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
