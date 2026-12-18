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
