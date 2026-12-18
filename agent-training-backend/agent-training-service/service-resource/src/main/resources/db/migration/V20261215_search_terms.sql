-- PostgreSQL 15/16、UTF-8。jsonb_send 第一个字节是协议版本，之后为与 content::text 相同的规范文本。
-- 两个投影在正文写入时同时更新，避免每次授权检查解压和重新散列所有文档。
ALTER TABLE knowledge_document_content
    ADD COLUMN IF NOT EXISTS content_digest TEXT GENERATED ALWAYS AS
        (encode(sha256(substring(jsonb_send(content) FROM 2)), 'hex')) STORED,
    ADD COLUMN IF NOT EXISTS has_segments BOOLEAN GENERATED ALWAYS AS
        (coalesce(content->>'stage','SEGMENTED')='SEGMENTED'
            AND jsonb_typeof(content->'segments') IS NOT DISTINCT FROM 'array') STORED;

-- 分段为空投影表示等待离线升级。后台仅根据已提交的正文和向量回填，无需重调模型。
ALTER TABLE knowledge_native_segment ADD COLUMN IF NOT EXISTS lexemes TSVECTOR;
CREATE INDEX IF NOT EXISTS idx_knowledge_segment_lexemes ON knowledge_native_segment USING gin (lexemes);
CREATE INDEX IF NOT EXISTS idx_knowledge_segment_unindexed
    ON knowledge_native_segment(dataset_id,document_id,segment_id) WHERE lexemes IS NULL;
