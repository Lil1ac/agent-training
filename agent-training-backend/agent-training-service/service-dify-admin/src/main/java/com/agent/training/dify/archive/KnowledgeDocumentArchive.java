package com.agent.training.dify.archive;

import com.agent.training.common.model.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class KnowledgeDocumentArchive {
    private final JdbcTemplate jdbc;

    public void saveOriginal(String datasetId, String documentId, String fileName, String mimeType, byte[] contents) {
        save(new SourceDocument(datasetId, documentId, fileName, "upload_file"), "stored", mimeType, contents);
    }

    private void save(SourceDocument document, String status, String mimeType, byte[] contents) {
        // 原件随平台上传事务持久化，重试不得覆盖已保存的内容。
        jdbc.update("""
                INSERT INTO knowledge_document_archive
                  (dataset_id, document_id, file_name, source_type, archive_status,
                   mime_type, content_size, sha256, original_content)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (dataset_id, document_id) DO UPDATE SET
                  file_name = EXCLUDED.file_name, source_type = EXCLUDED.source_type,
                  archive_status = EXCLUDED.archive_status, mime_type = EXCLUDED.mime_type,
                  content_size = EXCLUDED.content_size, sha256 = EXCLUDED.sha256,
                  original_content = EXCLUDED.original_content
                WHERE knowledge_document_archive.original_content IS NULL
                  AND knowledge_document_archive.deleted_at IS NULL
                """, document.datasetId(), document.documentId(), document.fileName(), document.sourceType(), status,
                mimeType, contents == null ? null : (long) contents.length, checksum(contents), contents);
    }

    public boolean hasOriginal(String datasetId, String documentId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM knowledge_document_archive WHERE dataset_id=? AND document_id=?
                    AND archive_status='stored' AND original_content IS NOT NULL AND deleted_at IS NULL)
                """, Boolean.class, datasetId, documentId));
    }

    public Optional<Original> original(String datasetId, String documentId) {
        return jdbc.query("""
                SELECT file_name, original_content FROM knowledge_document_archive
                WHERE dataset_id = ? AND document_id = ? AND archive_status = 'stored' AND deleted_at IS NULL
                """, (rs, row) -> new Original(rs.getString("file_name"), rs.getBytes("original_content")),
                datasetId, documentId).stream().findFirst();
    }

    public void hideDocument(String datasetId, String documentId) {
        jdbc.update("""
                UPDATE knowledge_document_archive SET deleted_at = CURRENT_TIMESTAMP
                WHERE dataset_id = ? AND document_id = ? AND deleted_at IS NULL
                """, datasetId, documentId);
    }

    public void hideDataset(String datasetId) {
        jdbc.update("""
                UPDATE knowledge_document_archive SET deleted_at = CURRENT_TIMESTAMP
                WHERE dataset_id = ? AND deleted_at IS NULL
                """, datasetId);
    }

    public PageResult<DocumentItem> list(String keyword, int page, int size) {
        String pattern = "%" + (keyword == null ? "" : keyword.trim()) + "%";
        Long total = jdbc.queryForObject("""
                SELECT count(*) FROM knowledge_document_archive
                WHERE deleted_at IS NULL AND file_name ILIKE ?
                """, Long.class, pattern);
        List<DocumentItem> items = jdbc.query("""
                SELECT id, dataset_id, document_id, file_name, source_type, archive_status, content_size, sha256, archived_at
                FROM knowledge_document_archive WHERE deleted_at IS NULL AND file_name ILIKE ?
                ORDER BY archived_at DESC, id LIMIT ? OFFSET ?
                """, (rs, row) -> new DocumentItem(rs.getObject("id", UUID.class), rs.getString("dataset_id"),
                rs.getString("document_id"), rs.getString("file_name"), rs.getString("source_type"),
                rs.getString("archive_status"), rs.getObject("content_size", Long.class),
                rs.getString("sha256"), rs.getObject("archived_at", OffsetDateTime.class)),
                pattern, size, (long) (page - 1) * size);
        return new PageResult<>(items, total == null ? 0 : total, page, size);
    }

    private static String checksum(byte[] contents) {
        if (contents == null) return null;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contents));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    public record SourceDocument(String datasetId, String documentId, String fileName, String sourceType) {}

    public record Original(String fileName, byte[] contents) {}

    public record DocumentItem(UUID id, String datasetId, String documentId, String fileName,
                               String sourceType, String archiveStatus, Long contentSize, String sha256,
                               OffsetDateTime archivedAt) {}
}
