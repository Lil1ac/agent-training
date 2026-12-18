package com.agent.training.resource.archive;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "KNOWLEDGE_TEST_JDBC_URL", matches = ".+")
class StoragePostgresTest {
    private final String schema = "storage_it_" + UUID.randomUUID().toString().replace("-", "");
    private final ObjectBucket bucket = mock(ObjectBucket.class);
    private final ObjectTransfer transfer = new ObjectTransfer(bucket);
    private JdbcTemplate admin, jdbc;

    @BeforeEach void setup() throws Exception {
        var ds = new PGSimpleDataSource();
        ds.setURL(System.getenv("KNOWLEDGE_TEST_JDBC_URL"));
        ds.setUser(System.getenv("KNOWLEDGE_TEST_DB_USER"));
        ds.setPassword(System.getenv("KNOWLEDGE_TEST_DB_PASSWORD"));
        admin = new JdbcTemplate(ds);
        admin.execute("CREATE SCHEMA " + schema);
        ds.setCurrentSchema(schema);
        jdbc = new JdbcTemplate(ds);
        for (var file : new String[]{"schema.sql", "db/migration/V20261215_resource_objects.sql"}) {
            jdbc.execute(new ClassPathResource(file).getContentAsString(StandardCharsets.UTF_8));
        }
        when(bucket.enabled()).thenReturn(true);
    }

    @AfterEach void remove() {
        if (admin != null) admin.execute("DROP SCHEMA " + schema + " CASCADE");
    }

    @Test void attachmentIsPrivateTaskScopedExpiringAndDoesNotExposeOriginalBytes() {
        var reader = new com.agent.training.resource.nativeflow.NativeDocumentReader("", "");
        var store = new com.agent.training.resource.nativeflow.WorkflowAttachments(jdbc, reader,
                new org.springframework.jdbc.support.JdbcTransactionManager(jdbc.getDataSource()));
        var actor = UUID.randomUUID();
        var task = UUID.randomUUID();
        var data = "课程资料".getBytes(StandardCharsets.UTF_8);
        var id = store.upload(new com.agent.training.workflow.client.NodeRuntimeClient.Upload(actor, task, "测试.md", data));
        assertThat(store.resolve(actor, task, id)).isEqualTo("课程资料");
        assertThatThrownBy(() -> store.resolve(UUID.randomUUID(), task, id)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.resolve(actor, UUID.randomUUID(), id)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.upload(new com.agent.training.workflow.client.NodeRuntimeClient.Upload(
                actor, task, "../file.txt", data))).isInstanceOf(IllegalArgumentException.class);
        when(bucket.read(any(), anyInt())).thenReturn(data);
        var mover = new ObjectMover(jdbc, bucket, transfer, false);
        mover.drain();
        assertThat(jdbc.queryForObject("SELECT original_content IS NULL FROM workflow_attachment", Boolean.class)).isTrue();
        assertThat(store.resolve(actor, task, id)).isEqualTo("课程资料");
        jdbc.update("UPDATE workflow_attachment SET expires_at=now()-interval '1 second'");
        assertThatThrownBy(() -> store.resolve(actor, task, id)).isInstanceOf(IllegalArgumentException.class);
        mover.drain();
        verify(bucket).remove("input/" + id + "/" + ObjectTransfer.digest(data));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workflow_attachment", Long.class)).isZero();
    }

    @Test void expiredBytesAndIdentityAreRemovedEvenWhenRemoteDeletesFail() {
        var id = UUID.randomUUID();
        var data = new byte[]{8, 9};
        var digest = ObjectTransfer.digest(data);
        String key = ObjectTransfer.key("input", id, digest);
        jdbc.update("""
                INSERT INTO workflow_attachment (id,actor_id,task_id,file_name,content_size,sha256,
                                                 original_content,object_key,extracted_text,expires_at)
                VALUES (?,gen_random_uuid(),gen_random_uuid(),'lesson.md',2,?,?,?,'合成资料',now()-interval '1 minute')
                """, id, digest, data, key);
        when(bucket.enabled()).thenReturn(false);
        var mover = new ObjectMover(jdbc, bucket, transfer, false);
        mover.drain();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workflow_attachment", Long.class)).isZero();
        verify(bucket, never()).remove(key);
        when(bucket.enabled()).thenReturn(true);
        doThrow(new IllegalStateException()).doNothing().when(bucket).remove(key);
        mover.drain();
        assertThat(jdbc.queryForObject("SELECT id FROM workflow_attachment_cleanup", UUID.class)).isEqualTo(id);
        // 未到租约不能重复删除，恢复后仍然按确定键重试。
        mover.drain();
        verify(bucket, times(1)).remove(key);
        jdbc.update("UPDATE workflow_attachment_cleanup SET retry_at=now()");
        mover.drain();
        verify(bucket, times(2)).remove(key);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workflow_attachment_cleanup", Long.class)).isZero();
    }

    @Test void delayedUploadCannotOutliveCleanupWithoutARecord() {
        UUID id = UUID.randomUUID();
        String digest = ObjectTransfer.digest(new byte[]{42});
        jdbc.update("""
                INSERT INTO workflow_attachment (id,actor_id,task_id,file_name,content_size,sha256,
                                                 original_content,extracted_text,expires_at,move_after)
                VALUES (?,gen_random_uuid(),gen_random_uuid(),'input.txt',1,?,decode('2a','hex'),'资料',
                        now()-interval '1 second',now()+interval '1 minute')
                """, id, digest);
        var mover = new ObjectMover(jdbc, bucket, transfer, false);
        mover.drain();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workflow_attachment", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT retry_at>now() FROM workflow_attachment_cleanup WHERE id=?",
                Boolean.class, id)).isTrue();
        verify(bucket, never()).remove(anyString());
        jdbc.update("UPDATE workflow_attachment_cleanup SET retry_at=now()");
        mover.drain();
        verify(bucket).remove("input/" + id + "/" + digest);
    }

    @Test void upgradeOnlyBackfillsMissingMetadataFromExistingBytes() throws Exception {
        // 旧数据可能没有摘要。已有且与正文不符的摘要应当暴露损坏，不能用当前字节覆盖。
        jdbc.update("""
                INSERT INTO knowledge_document_archive
                    (dataset_id,document_id,file_name,source_type,archive_status,original_content,sha256)
                VALUES ('ds','old','a.txt','upload_file','stored',decode('0102','hex'),NULL),
                       ('ds','corrupt','b.txt','upload_file','stored',decode('0304','hex'),repeat('0',64)),
                       ('ds','absent','c.txt','upload_file','missing_source',NULL,NULL)
                """);
        var migration = new ClassPathResource("db/migration/V20261215_resource_objects.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(migration);
        jdbc.execute(migration);
        var data = new byte[]{1, 2};
        var sum = ObjectTransfer.digest(data);
        assertThat(jdbc.queryForObject("SELECT sha256 FROM knowledge_document_archive WHERE document_id='old'",
                String.class)).isEqualTo(sum);
        assertThat(jdbc.queryForObject("SELECT content_size FROM knowledge_document_archive WHERE document_id='old'",
                Long.class)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("SELECT sha256 FROM knowledge_document_archive WHERE document_id='corrupt'",
                String.class)).isEqualTo("0".repeat(64));
        assertThat(jdbc.queryForObject("SELECT sha256 IS NULL AND content_size IS NULL FROM knowledge_document_archive "
                + "WHERE document_id='absent'", Boolean.class)).isTrue();
        var archive = new KnowledgeDocumentArchive(jdbc, transfer);
        assertThat(archive.original("ds", "old").orElseThrow().contents()).isEqualTo(data);
        assertThatThrownBy(() -> archive.original("ds", "corrupt")).isInstanceOf(IllegalStateException.class);
    }

    @Test void failedCopyKeepsLocalBytesAndCanBeRetriedAndRestored() {
        var archive = new KnowledgeDocumentArchive(jdbc, transfer);
        var mover = new ObjectMover(jdbc, bucket, transfer, false);
        var data = new byte[]{4, 5};
        archive.saveOriginal("dataset", "doc", "a.png", "image/png", data);
        when(bucket.read(any(), eq(2))).thenReturn(new byte[]{1, 2}, data);
        mover.drain();
        assertThat(archive.original("dataset", "doc").orElseThrow().contents()).isEqualTo(data);
        assertThat(jdbc.queryForObject("SELECT object_key IS NULL FROM knowledge_document_archive", Boolean.class)).isTrue();
        jdbc.update("UPDATE knowledge_document_archive SET move_after=now()");
        mover.drain();
        assertThat(jdbc.queryForObject("SELECT original_content IS NULL FROM knowledge_document_archive", Boolean.class)).isTrue();
        assertThat(archive.hasOriginal("dataset", "doc")).isTrue();
        archive.saveOriginal("dataset", "doc", "other.txt", "text/plain", new byte[]{7});
        assertThat(archive.original("dataset", "doc").orElseThrow().fileName()).isEqualTo("a.png");
        when(bucket.read(any(), eq(2))).thenThrow(new IllegalStateException()).thenReturn(data);
        assertThatThrownBy(() -> archive.original("dataset", "doc")).isInstanceOf(IllegalStateException.class);
        new ObjectMover(jdbc, bucket, transfer, true).drain();
        assertThat(jdbc.queryForObject("SELECT original_content FROM knowledge_document_archive", byte[].class)).isEqualTo(data);
        archive.hideDocument("dataset", "doc");
        assertThat(archive.hasOriginal("dataset", "doc")).isFalse();
        assertThat(archive.original("dataset", "doc")).isEmpty();
    }
}
