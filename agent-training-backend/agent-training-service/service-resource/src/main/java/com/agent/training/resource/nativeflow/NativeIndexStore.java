package com.agent.training.resource.nativeflow;

import com.agent.training.resource.knowledge.KnowledgeSyncStore;
import com.agent.training.resource.knowledge.KnowledgeSyncStore.Job;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class NativeIndexStore {
    static final int MAX_SEGMENTS = 1024;
    private final KnowledgeSyncStore sync;
    private final JdbcTemplate jdbc;

    record Row(UUID segment, String body, byte[] vector) {}

    @Transactional
    public void publish(Job job, JsonNode parsed, Long revision, List<Row> rows) {
        // 先按租约、任务版本和配置行锁完成 CAS。事务提交前外部读者看不到 READY 或部分新分段。
        if (!sync.finishIndex(job, revision, parsed)) return;
        if ("dataset".equals(job.kind())) {
            // 整库重建一定先领到父任务。清空上代后，配置表的 rebuilding 阻止读到不完整索引。
            jdbc.update("DELETE FROM knowledge_native_segment WHERE dataset_id=?", job.datasetId());
            return;
        }
        jdbc.update("DELETE FROM knowledge_native_segment WHERE dataset_id=? AND document_id=?",
                job.datasetId(), job.sourceId());
        if (job.deleted() || rows.isEmpty()) return;
        Long current = jdbc.queryForObject("SELECT count(*) FROM knowledge_native_segment WHERE dataset_id=?",
                Long.class, job.datasetId());
        if (current == null || current + rows.size() > MAX_SEGMENTS) {
            throw new IllegalArgumentException("每个知识库最多 1024 个启用分段，请拆分资料");
        }
        boolean accelerated = vectorColumn();
        String insert = "INSERT INTO knowledge_native_segment "
                + "(dataset_id,document_id,segment_id,sync_revision,model_revision,body,embedding,lexemes"
                + (accelerated ? ",embedding_vec" : "") + ") VALUES (?,?,?,?,?,?,?," + TERMS
                + (accelerated ? ",?::vector" : "") + ")";
        jdbc.batchUpdate(insert, rows, 32, (statement, row) -> {
            statement.setString(1, job.datasetId());
            statement.setString(2, job.sourceId());
            statement.setObject(3, row.segment());
            statement.setLong(4, job.revision());
            statement.setObject(5, revision);
            statement.setString(6, row.body());
            statement.setBytes(7, row.vector());
            var terms = SearchTerms.document(row.body());
            statement.setString(8, terms.words());
            statement.setString(9, terms.grams());
            if (accelerated) statement.setString(10, NativeRanker.projection(row.vector()));
        });
    }

    List<String> document(UUID dataset, UUID document) {
        // 分段 UUID 不含位置信息。以编辑后的数组为序，只允许同一文档、同一索引修订的启用分段。
        // LEFT JOIN 保留缺失行，调用方据此拒绝不完整的正文。
        return jdbc.query("""
                SELECT CASE WHEN part.item->>'sourcePage' IS NOT NULL AND
                    lag(part.item->>'sourcePage') OVER (ORDER BY part.seq) <> part.item->>'sourcePage'
                    THEN chr(10) || s.body ELSE s.body END
                FROM knowledge_document_content v
                JOIN student_dataset_document d ON d.dataset_id=v.dataset_id AND d.document_id=v.document_id AND d.deleted=0
                JOIN knowledge_sync_job j ON j.dataset_id=v.dataset_id AND j.source_id=v.document_id
                    AND j.kind='document' AND j.status='READY' AND NOT j.deleted
                CROSS JOIN LATERAL jsonb_array_elements(v.content->'segments') WITH ORDINALITY AS part(item, seq)
                LEFT JOIN knowledge_native_segment s ON s.dataset_id=v.dataset_id AND s.document_id=v.document_id
                    AND s.sync_revision=j.revision AND s.segment_id=CAST(part.item->>'id' AS uuid)
                    AND s.body=part.item->>'content'
                WHERE v.dataset_id=? AND v.document_id=? AND coalesce((part.item->>'enabled')::boolean,true)
                ORDER BY part.seq LIMIT 257
                """, (rs, i) -> rs.getString(1), dataset.toString(), document.toString());
    }

    record Entry(UUID document, UUID segment, String body, Long revision, byte[] vector) {}

    private static final String TERMS = """
            setweight(to_tsvector('simple', ?), 'A') || setweight(to_tsvector('simple', ?), 'C')
            """;
    private static final String ACTIVE = """
            FROM knowledge_native_segment s
            JOIN knowledge_sync_job j ON j.dataset_id=s.dataset_id AND j.source_id=s.document_id
                AND j.kind='document' AND j.status='READY' AND NOT j.deleted
                AND j.revision=s.sync_revision
            JOIN student_dataset_document d ON d.dataset_id=s.dataset_id AND d.document_id=s.document_id AND d.deleted=0
            WHERE s.dataset_id=?
            """;
    private static final String COLUMNS = "s.document_id,s.segment_id,s.body,s.model_revision";

    private boolean vectorColumn() {
        // 维护账号可独立安装扩展。不在进程启动时缓存能力，避免在线升级后只写入部分投影。
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM pg_attribute
                    WHERE attrelid='knowledge_native_segment'::regclass
                    AND attname='embedding_vec' AND NOT attisdropped)
                """, Boolean.class));
    }

    @Transactional
    public int repair() {
        boolean accelerated = vectorColumn();
        String missing = "lexemes IS NULL" + (accelerated ? " OR (octet_length(embedding)=4096 AND embedding_vec IS NULL)" : "");
        record Pending(String dataset, String document, UUID id, String body, byte[] vector) {}
        var pending = jdbc.query("SELECT dataset_id,document_id,segment_id,body,embedding "
                + "FROM knowledge_native_segment WHERE " + missing
                + " ORDER BY dataset_id,document_id,segment_id FOR UPDATE SKIP LOCKED LIMIT 16",
                (rs, i) -> new Pending(rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class),
                        rs.getString(4), rs.getBytes(5)));
        if (pending.isEmpty()) return 0;
        String update = "UPDATE knowledge_native_segment SET lexemes=" + TERMS
                + (accelerated ? ",embedding_vec=?::vector" : "")
                + " WHERE dataset_id=? AND document_id=? AND segment_id=?";
        jdbc.batchUpdate(update, pending, 16, (st, row) -> {
            var terms = SearchTerms.document(row.body());
            int n = 1;
            st.setString(n++, terms.words());
            st.setString(n++, terms.grams());
            if (accelerated) st.setString(n++, NativeRanker.projection(row.vector()));
            st.setString(n++, row.dataset());
            st.setString(n++, row.document());
            st.setObject(n, row.id());
        });
        return pending.size();
    }

    private static Entry hit(java.sql.ResultSet rs, int ignored) throws java.sql.SQLException {
        return new Entry(UUID.fromString(rs.getString(1)), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getObject(4, Long.class), null);
    }

    @Transactional(readOnly = true)
    public List<Entry> lexical(UUID dataset, String question, int limit) {
        String query = SearchTerms.query(question);
        if (query.isEmpty()) return List.of();
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 " + ACTIVE + " AND s.lexemes IS NULL)",
                Boolean.class, dataset.toString()))) throw new IllegalArgumentException("全文索引正在升级，请稍后重试");
        // 使用可索引的 @@ 条件，语料库、在用文档和当前修订在同一条 SQL 内过滤。
        return jdbc.query("SELECT " + COLUMNS + ",ts_rank_cd(s.lexemes,to_tsquery('simple',?),32) AS score "
                + ACTIVE + " AND s.lexemes @@ to_tsquery('simple',?) ORDER BY score DESC,s.document_id,s.segment_id LIMIT ?",
                NativeIndexStore::hit, query, dataset.toString(), query, limit);
    }

    int vectorCount(UUID dataset, long revision) {
        return jdbc.queryForObject("SELECT count(*),count(s.model_revision) FILTER (WHERE s.model_revision=?) "
                + ACTIVE, (rs, i) -> {
                    if (rs.getInt(1) != rs.getInt(2)) throw new IllegalArgumentException("请先配置同一向量模型并重建索引");
                    return rs.getInt(1);
                }, revision, dataset.toString());
    }

    @Transactional(readOnly = true)
    public List<Entry> semantic(UUID dataset, long revision, float[] query, int limit) {
        int count = vectorCount(dataset, revision);
        if (count == 0) return List.of();
        if (query.length == 1024 && vectorColumn()) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 " + ACTIVE
                    + " AND s.embedding_vec IS NULL)", Boolean.class, dataset.toString()))) {
                throw new IllegalArgumentException("向量投影缺失或维度已变化，请等待升级或重建索引");
            }
            // pgvector 0.8+ 在按库过滤时继续扫描。设置只在当前短事务生效。
            jdbc.execute("SET LOCAL hnsw.iterative_scan = 'strict_order'");
            var literal = NativeRanker.projection(NativeRanker.encode(query));
            var candidates = vectors(dataset, revision, literal, limit, false);
            if (candidates.size() < Math.min(count, limit)) {
                // 近似检索被其他租户挤占时，改用本库内精确排序补齐，绝不扩大数据范围。
                return vectors(dataset, revision, literal, limit, true);
            }
            return candidates;
        }
        // 无向量扩展或自定义维度仍支持原有的小型知识库，严格限制回传规模。
        if (count > MAX_SEGMENTS) throw new IllegalArgumentException("请启用 pgvector 或拆分知识库");
        var rows = read(dataset, true);
        if (rows.size() != count || rows.stream().anyMatch(row -> !Long.valueOf(revision).equals(row.revision()))) {
            throw new IllegalArgumentException("向量修订已变化");
        }
        record Scored(Entry row, double score) {}
        return rows.stream().map(row -> new Scored(row, NativeRanker.similarity(row.vector(), query)))
                .sorted(java.util.Comparator.comparingDouble(Scored::score).reversed())
                .limit(limit).map(Scored::row).toList();
    }

    private List<Entry> vectors(UUID dataset, long revision, String vector, int limit, boolean exact) {
        // 内层 ORDER BY 仅包含距离运算符，允许优化器使用 HNSW。+0 强制精确路径跳过近似索引。
        return jdbc.query("WITH nearest AS MATERIALIZED (SELECT " + COLUMNS
                + ", (s.embedding_vec <=> ?::vector)" + (exact ? "+0" : "") + " AS distance "
                + ACTIVE + " AND s.model_revision=? AND s.embedding_vec IS NOT NULL ORDER BY distance LIMIT ?) "
                + "SELECT * FROM nearest ORDER BY distance,document_id,segment_id",
                NativeIndexStore::hit, vector, dataset.toString(), revision, limit);
    }

    List<Entry> read(UUID dataset, boolean semantic) {
        return jdbc.query("SELECT " + COLUMNS + ", CASE WHEN ? THEN s.embedding END "
                + ACTIVE + " ORDER BY s.document_id,s.segment_id LIMIT ?",
                (rs, i) -> new Entry(UUID.fromString(rs.getString(1)), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getObject(4, Long.class), rs.getBytes(5)),
                semantic, dataset.toString(), MAX_SEGMENTS + 1);
    }
}
