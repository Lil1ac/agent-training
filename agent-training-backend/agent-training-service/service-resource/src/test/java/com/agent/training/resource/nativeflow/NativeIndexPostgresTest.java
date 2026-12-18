package com.agent.training.resource.nativeflow;

import com.agent.training.resource.knowledge.KnowledgeContentStore;
import com.agent.training.resource.knowledge.KnowledgeSyncStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "KNOWLEDGE_TEST_JDBC_URL", matches = ".+")
class NativeIndexPostgresTest {
    @Test
    void staleOrExpiredLeaseCannotReplaceIndexAndFailedInsertDoesNotExposeReady() throws Exception {
        String schema = "native_index_" + UUID.randomUUID().toString().replace("-", "");
        var ds = new PGSimpleDataSource();
        ds.setURL(System.getenv("KNOWLEDGE_TEST_JDBC_URL"));
        ds.setUser(System.getenv("KNOWLEDGE_TEST_DB_USER"));
        ds.setPassword(System.getenv("KNOWLEDGE_TEST_DB_PASSWORD"));
        var jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA " + schema);
        try {
            ds.setCurrentSchema(schema);
            jdbc.execute(new ClassPathResource("schema.sql").getContentAsString(StandardCharsets.UTF_8));
            String migration = new ClassPathResource("db/migration/V20261214_native_segments.sql")
                    .getContentAsString(StandardCharsets.UTF_8);
            jdbc.execute(migration);
            jdbc.execute(migration);
            var tx = new TransactionTemplate(new JdbcTransactionManager(ds));
            var json = new ObjectMapper();
            var sync = new KnowledgeSyncStore(jdbc, json, new KnowledgeContentStore(jdbc, json));
            var index = new NativeIndexStore(sync, jdbc);
            var id = UUID.randomUUID();
            var doc = UUID.randomUUID().toString();
            jdbc.update("INSERT INTO knowledge_dataset_configuration(dataset_id,configuration) VALUES (?,'{}')", id.toString());
            jdbc.update("INSERT INTO student_dataset_document(dataset_id,document_id,user_id,file_name) VALUES (?,?,?,'lesson.md')",
                    id.toString(), doc, UUID.randomUUID());
            var metadata = json.createObjectNode();
            sync.enqueue("document", doc, id.toString(), metadata);
            var row = new NativeIndexStore.Row(UUID.randomUUID(), "正文", null);
            var invalid = tx.execute(status -> sync.claim());
            tx.executeWithoutResult(status -> sync.rejectDocument(invalid, "损坏的文档"));
            assertEquals("FAILED", sync.find("document", doc).status());
            assertEquals(Boolean.TRUE, jdbc.queryForObject(
                    "SELECT retry_at='infinity'::timestamptz FROM knowledge_sync_job WHERE id=?", Boolean.class, invalid.id()));
            assertNull(tx.execute(status -> sync.claim()));
            sync.retry("document", doc);
            var old = tx.execute(status -> sync.claim());
            tx.executeWithoutResult(status -> sync.rejectDocument(invalid, "旧任务失效"));
            assertEquals("SYNCING", sync.find("document", doc).status());
            sync.replaceForRebuild(old, metadata);
            tx.executeWithoutResult(status -> index.publish(old, null, null, List.of(row)));
            assertEquals("PENDING", sync.find("document", doc).status());
            var expired = tx.execute(status -> sync.claim());
            jdbc.update("UPDATE knowledge_sync_job SET lease_until=now()-interval '1 minute' WHERE id=?", expired.id());
            tx.executeWithoutResult(status -> index.publish(expired, null, null, List.of(row)));
            assertTrue(index.read(id, false).isEmpty());
            var current = tx.execute(status -> sync.claim());
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                    tx.executeWithoutResult(status -> index.publish(current, null, null, List.of(row, row))));
            assertEquals("SYNCING", sync.find("document", doc).status());
            assertTrue(index.read(id, false).isEmpty());
            tx.executeWithoutResult(status -> index.publish(current, null, null, List.of(row)));
            assertEquals("正文", index.read(id, false).get(0).body());
            assertEquals("正文", index.lexical(id, "正文", 3).get(0).body());
            assertTrue(index.lexical(id, "hello' | !:*", 3).isEmpty());
            jdbc.update("UPDATE knowledge_native_segment SET lexemes=NULL WHERE dataset_id=?", id.toString());
            assertThrows(IllegalArgumentException.class, () -> index.lexical(id, "正文", 2));
            assertEquals(1, index.repair());
            assertEquals(0, index.repair());
            assertEquals("正文", index.lexical(id, "正", 2).get(0).body());
            tx.executeWithoutResult(status -> index.publish(expired, null, null, List.of()));
            assertEquals(1, index.read(id, false).size());
            sync.replaceForRebuild(sync.find("document", doc), metadata);
            var next = tx.execute(status -> sync.claim());
            var vector = NativeRanker.encode(new float[]{1, 0});
            tx.executeWithoutResult(status -> index.publish(next, null, 9L, List.of(
                    new NativeIndexStore.Row(UUID.randomUUID(), "实训平台 课程 CS101", vector),
                    new NativeIndexStore.Row(UUID.randomUUID(), "大语言模型", NativeRanker.encode(new float[]{0, 1})))));
            assertEquals("实训平台 课程 CS101", index.lexical(id, "cs101", 1).get(0).body());
            assertTrue(index.lexical(id, "cs10", 2).isEmpty());
            assertEquals("大语言模型", index.lexical(id, "语言模型", 1).get(0).body());
            assertEquals("大语言模型", index.semantic(id, 9L, new float[]{0, 1}, 1).get(0).body());
            assertThrows(IllegalArgumentException.class, () -> index.semantic(id, 8L, new float[]{0, 1}, 1));
            assertThrows(IllegalArgumentException.class, () -> index.semantic(id, 9L, new float[]{1}, 1));
            sync.delete("document", doc, id.toString());
            assertTrue(index.lexical(id, "语言", 1).isEmpty());
            assertTrue(index.read(id, false).isEmpty());
            var delete = tx.execute(status -> sync.claim());
            tx.executeWithoutResult(status -> index.publish(delete, null, null, List.of()));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM knowledge_native_segment", Integer.class));
        } finally {
            ds.setCurrentSchema("public");
            jdbc.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }
}
