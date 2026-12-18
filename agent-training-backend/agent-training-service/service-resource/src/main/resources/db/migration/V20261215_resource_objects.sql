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
