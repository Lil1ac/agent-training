-- gen_random_uuid 用于数据库默认主键；业务代码也会主动生成 UUID，避免扩展缺失时插入失败。
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 平台共享的教学数据源。只初始化缺失项，升级时不重写发布者维护过的值。
CREATE TABLE IF NOT EXISTS resource_practice_entry (
    tool VARCHAR(40) NOT NULL,
    subject VARCHAR(100) NOT NULL,
    aliases TEXT NOT NULL,
    content TEXT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    revision BIGINT NOT NULL DEFAULT 1,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    editor_id UUID,
    PRIMARY KEY(tool,subject)
);
INSERT INTO resource_practice_entry(tool,subject,aliases,content) VALUES
    ('library.stock','活着','活着','《活着》可借3本，位于二楼。'),
    ('library.stock','围城','围城','《围城》可借0本，位于三楼。'),
    ('library.stock','边城','边城','《边城》可借1本，位于一楼。'),
    ('library.policy','续借','续借','每本书可续借1次。'),
    ('library.policy','借期','借期|多久|多少天|几天','图书借期为30天。'),
    ('library.policy','上限','几本|上限','每人最多借5本书。'),
    ('campus.rules','请假','请假|审批','[D1] 请假不超过3天由辅导员审批，超过3天由学院审批。'),
    ('campus.rules','活动室','活动室|预约','[D2] 活动室需提前2天预约。'),
    ('campus.rules','学生证','学生证|补办','[D3] 补办学生证请前往学生服务中心。'),
    ('travel.weather','杭州','杭州','浙江省博物馆'),
    ('travel.weather','南京','南京','南京博物院'),
    ('travel.weather','苏州','苏州','拙政园'),
    ('travel.hours','浙江省博物馆','浙江省博物馆','09:00'),
    ('travel.hours','南京博物院','南京博物院','08:30'),
    ('travel.hours','拙政园','拙政园','07:30')
ON CONFLICT (tool,subject) DO NOTHING;

-- 资料库所有者和共享范围。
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

-- 文档记录关联上传者、知识库和索引进度。
CREATE TABLE IF NOT EXISTS student_dataset_document (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    dataset_id VARCHAR(255) NOT NULL,
    document_id VARCHAR(255) NOT NULL,
    file_name VARCHAR(512) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_student_dataset_document_dataset ON student_dataset_document(dataset_id) WHERE deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS idx_student_dataset_document_id ON student_dataset_document(document_id);

-- 上传原件与索引分开保存。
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

-- 原件行也是待搬运记录。NULL move_after 表示从未领取或上一次切换完成。
ALTER TABLE knowledge_document_archive ADD COLUMN IF NOT EXISTS object_key TEXT;
ALTER TABLE knowledge_document_archive ADD COLUMN IF NOT EXISTS move_after TIMESTAMPTZ;
-- 只补本地仍有字节的旧记录。保留既有摘要和长度，以便搬运时发现损坏。
UPDATE knowledge_document_archive
SET sha256=coalesce(sha256,encode(sha256(original_content),'hex')),
    content_size=coalesce(content_size,octet_length(original_content))
WHERE archive_status='stored' AND original_content IS NOT NULL
    AND (sha256 IS NULL OR content_size IS NULL);
CREATE INDEX IF NOT EXISTS idx_knowledge_archive_move
    ON knowledge_document_archive(move_after NULLS FIRST, id)
    WHERE original_content IS NOT NULL AND archive_status='stored' AND deleted_at IS NULL;

-- 临时附件只绑定上传用户和任务，绝不混入共享知识库及归档列表。
CREATE TABLE IF NOT EXISTS workflow_attachment (
    id UUID PRIMARY KEY,
    actor_id UUID NOT NULL,
    task_id UUID NOT NULL,
    file_name TEXT NOT NULL,
    content_size BIGINT NOT NULL CHECK (content_size BETWEEN 1 AND 10485760),
    sha256 CHAR(64) NOT NULL,
    original_content BYTEA,
    object_key TEXT,
    move_after TIMESTAMPTZ,
    extracted_text TEXT NOT NULL CHECK (char_length(extracted_text) BETWEEN 1 AND 12000),
    expires_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP + interval '24 hours',
    CHECK (original_content IS NOT NULL OR object_key IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS idx_workflow_attachment_actor ON workflow_attachment(actor_id, expires_at);
CREATE INDEX IF NOT EXISTS idx_workflow_attachment_expiry ON workflow_attachment(expires_at);
CREATE INDEX IF NOT EXISTS idx_workflow_attachment_move ON workflow_attachment(move_after NULLS FIRST, id)
    WHERE original_content IS NOT NULL;

-- 到期先清除身份、正文和原始字节。即使桶离线，也只留下删除对象所需的键和重试时间。
CREATE TABLE IF NOT EXISTS workflow_attachment_cleanup (
    id UUID PRIMARY KEY,
    sha256 CHAR(64) NOT NULL,
    retry_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_workflow_attachment_cleanup_retry ON workflow_attachment_cleanup(retry_at, id);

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

-- 配置变更触发整库重建。
CREATE TABLE IF NOT EXISTS knowledge_dataset_configuration (
    dataset_id VARCHAR(255) PRIMARY KEY,
    configuration JSONB NOT NULL,
    generation BIGINT NOT NULL DEFAULT 1 CHECK (generation > 0),
    rebuilding BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 平台正文与分段主数据。索引重建不能覆盖已经确认的版本。
CREATE TABLE IF NOT EXISTS knowledge_document_content (
    document_id VARCHAR(255) PRIMARY KEY,
    dataset_id VARCHAR(255) NOT NULL,
    content JSONB NOT NULL,
    revision BIGINT NOT NULL DEFAULT 1 CHECK (revision > 0),
    edited BOOLEAN NOT NULL DEFAULT false,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_knowledge_content_dataset ON knowledge_document_content(dataset_id);

-- PostgreSQL 15/16、UTF-8。jsonb_send 第一个字节是协议版本，之后为与 content::text 相同的规范文本。
-- 两个投影在正文写入时同时更新，避免每次授权检查解压和重新散列所有文档。
ALTER TABLE knowledge_document_content
    ADD COLUMN IF NOT EXISTS content_digest TEXT GENERATED ALWAYS AS
        (encode(sha256(substring(jsonb_send(content) FROM 2)), 'hex')) STORED,
    ADD COLUMN IF NOT EXISTS has_segments BOOLEAN GENERATED ALWAYS AS
        (coalesce(content->>'stage','SEGMENTED')='SEGMENTED'
            AND jsonb_typeof(content->'segments') IS NOT DISTINCT FROM 'array') STORED;

-- 独立引擎的可重建检索数据。正文和编辑记录仍以 knowledge_document_content 为准。
CREATE TABLE IF NOT EXISTS knowledge_native_segment (
    dataset_id VARCHAR(255) NOT NULL,
    document_id VARCHAR(255) NOT NULL,
    segment_id UUID NOT NULL,
    sync_revision BIGINT NOT NULL CHECK (sync_revision > 0),
    model_revision BIGINT,
    body TEXT NOT NULL CHECK (char_length(body) BETWEEN 1 AND 4000),
    embedding BYTEA,
    PRIMARY KEY (dataset_id, document_id, segment_id),
    CHECK ((embedding IS NULL) = (model_revision IS NULL)),
    CHECK (octet_length(embedding) BETWEEN 4 AND 16384 AND octet_length(embedding) % 4 = 0)
);

-- 分段为空投影表示等待离线升级。后台仅根据已提交的正文和向量回填，无需重调模型。
ALTER TABLE knowledge_native_segment ADD COLUMN IF NOT EXISTS lexemes TSVECTOR;
CREATE INDEX IF NOT EXISTS idx_knowledge_segment_lexemes ON knowledge_native_segment USING gin (lexemes);
CREATE INDEX IF NOT EXISTS idx_knowledge_segment_unindexed
    ON knowledge_native_segment(dataset_id,document_id,segment_id) WHERE lexemes IS NULL;
