-- 仅在已安装 pgvector 0.8+ 的集群中由维护账号执行。服务运行账号不建扩展。
CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;
-- IF NOT EXISTS 不升级已装扩展。旧版可能接受自定义 GUC 却不会按过滤条件继续扫描。
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_extension
        WHERE extname='vector' AND extnamespace='public'::regnamespace
          AND ARRAY[split_part(extversion,'.',1)::int,split_part(extversion,'.',2)::int] >= ARRAY[0,8]
    ) THEN
        RAISE EXCEPTION 'pgvector 0.8+ in public is required';
    END IF;
END $$;
ALTER TABLE knowledge_native_segment ADD COLUMN IF NOT EXISTS embedding_vec vector(1024);
CREATE INDEX IF NOT EXISTS idx_knowledge_segment_hnsw ON knowledge_native_segment
    USING hnsw (embedding_vec vector_cosine_ops) WITH (m=16, ef_construction=64);
CREATE INDEX IF NOT EXISTS idx_knowledge_segment_vector_pending
    ON knowledge_native_segment(dataset_id,document_id,segment_id)
    WHERE octet_length(embedding)=4096 AND embedding_vec IS NULL;
