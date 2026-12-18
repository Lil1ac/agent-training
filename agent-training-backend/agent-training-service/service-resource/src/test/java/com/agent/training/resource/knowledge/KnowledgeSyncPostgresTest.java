package com.agent.training.resource.knowledge;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.constant.RoleConstants;
import com.agent.training.resource.archive.KnowledgeDocumentArchive;
import com.agent.training.resource.dto.CreateStudentDatasetRequest;
import com.agent.training.resource.entity.StudentDataset;
import com.agent.training.resource.mapper.StudentDatasetMapper;
import com.agent.training.resource.mapper.StudentDatasetDocumentMapper;
import com.agent.training.resource.service.impl.StudentKnowledgeDatasetServiceImpl;
import com.agent.training.common.exception.BusinessException;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 真正的 PostgreSQL、MyBatis 和事务代理；测试只读写随机隔离 schema。 */
@EnabledIfEnvironmentVariable(named="KNOWLEDGE_TEST_JDBC_URL", matches=".+")
class KnowledgeSyncPostgresTest {
    private final String schema = "knowledge_it_" + UUID.randomUUID().toString().replace("-", "");
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final UUID owner = UUID.randomUUID();
    private JdbcTemplate admin, jdbc;
    private AnnotationConfigApplicationContext context;
    private KnowledgeSyncStore store;
    private KnowledgeDocumentArchive archive;
    private StudentKnowledgeDatasetServiceImpl service;
    private com.agent.training.model.client.PlatformModelClient models;
    private KnowledgeConfigurationStore configurations;
    private KnowledgeContentStore contents;
    private KnowledgeContentService contentService;
    @Configuration @EnableTransactionManagement(proxyTargetClass = true) static class TxConfig {}

    @BeforeEach void setup() throws Exception {
        admin = new JdbcTemplate(source());
        admin.execute("CREATE SCHEMA " + schema);
        var ds = source(); ds.setCurrentSchema(schema);
        jdbc = new JdbcTemplate(ds);
        jdbc.execute(new ClassPathResource("schema.sql").getContentAsString(StandardCharsets.UTF_8));
        // 升级脚本可重跑，不变更旧编号。
        jdbc.execute(new ClassPathResource("db/migration/V20261114_knowledge_sync.sql").getContentAsString(StandardCharsets.UTF_8));
        var config = new MybatisConfiguration(); config.getTypeHandlerRegistry().register(com.agent.training.common.handler.MyUUIDTypeHandler.class);
        config.addMapper(StudentDatasetMapper.class); config.addMapper(StudentDatasetDocumentMapper.class);
        var factory = new MybatisSqlSessionFactoryBean(); factory.setDataSource(ds); factory.setConfiguration(config);
        var sessions = new SqlSessionTemplate(factory.getObject());
        archive = new KnowledgeDocumentArchive(jdbc, mock(com.agent.training.resource.archive.ObjectTransfer.class));
        models = mock(com.agent.training.model.client.PlatformModelClient.class);
        configurations = new KnowledgeConfigurationStore(jdbc, json);
        contents = new KnowledgeContentStore(jdbc, json);
        context = new AnnotationConfigApplicationContext(); context.register(TxConfig.class);
        context.registerBean(PlatformTransactionManager.class, () -> new JdbcTransactionManager(ds));
        context.registerBean(KnowledgeSyncStore.class, () -> new KnowledgeSyncStore(jdbc, json, new KnowledgeContentStore(jdbc, json)));
        context.registerBean(StudentKnowledgeDatasetServiceImpl.class, () -> new StudentKnowledgeDatasetServiceImpl(
                sessions.getMapper(StudentDatasetMapper.class), sessions.getMapper(StudentDatasetDocumentMapper.class),
                archive, context.getBean(KnowledgeSyncStore.class), json, configurations, models, new KnowledgeContentStore(jdbc, json),
                new com.agent.training.resource.nativeflow.NativeDocumentReader("", "")));
        context.registerBean(KnowledgeContentService.class, () -> new KnowledgeContentService(contents, configurations,
                context.getBean(KnowledgeSyncStore.class), context.getBean(StudentKnowledgeDatasetServiceImpl.class)));
        context.refresh(); store = context.getBean(KnowledgeSyncStore.class);
        contentService = context.getBean(KnowledgeContentService.class);
        service = context.getBean(StudentKnowledgeDatasetServiceImpl.class);
    }
    @AfterEach void cleanup() {
        if (context != null) context.close();
        if (admin != null) admin.execute("DROP SCHEMA " + schema + " CASCADE");
    }
    private PGSimpleDataSource source() {
        var ds = new PGSimpleDataSource(); ds.setURL(System.getenv("KNOWLEDGE_TEST_JDBC_URL"));
        ds.setUser(System.getenv("KNOWLEDGE_TEST_DB_USER")); ds.setPassword(System.getenv("KNOWLEDGE_TEST_DB_PASSWORD"));
        return ds;
    }
    private StudentDataset create() {
        return create(false);
    }
    private StudentDataset create(boolean sharedForGrading) {
        var request = new CreateStudentDatasetRequest(); request.setName("离线资料-" + UUID.randomUUID());
        // 名称限制是 40 个字符。
        request.setName(request.getName().substring(0, 38));
        var settings = new com.agent.training.resource.dto.KnowledgeDatasetSettings(); settings.setIndexingTechnique("economy");
        request.setSettings(settings);
        request.setSharedForGrading(sharedForGrading);
        return service.createDataset(owner, request);
    }
    private MockMultipartFile file() { return new MockMultipartFile("file", "notes.txt", "text/plain", "platform original".getBytes(StandardCharsets.UTF_8)); }
    private void readyDataset() {
        var job = store.claim();
        assertThat(job.kind()).isEqualTo("dataset");
        assertThat(store.finishIndex(job, null, null)).isTrue();
    }

    @Test void offlineSaveKeepsOriginalAndStableGraphIds() throws Exception {
        var dataset = create();
        var document = service.uploadDocument(owner, dataset.getDatasetId(), file());
        assertThat(archive.original(dataset.getDatasetId(), document.getDocumentId()).orElseThrow().contents()).isEqualTo(file().getBytes());
        assertThat(service.listAvailableDatasets(owner, null)).extracting(v -> v.getId()).contains(dataset.getDatasetId());
        assertThat(service.listUploadRecords(owner, dataset.getDatasetId())).extracting(v -> v.getSyncStatus()).containsExactly("PENDING");
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(dataset.getDatasetId()))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(models);
    }

    @Test void singleDocumentBindsOnlyItsOwnRevisionButRetrievalStillRequiresTheEntireCorpus() {
        var versions = new KnowledgeGradingCorpus(jdbc);
        UUID dataset = UUID.randomUUID(), document = UUID.randomUUID(), other = UUID.randomUUID();
        String id = dataset.toString();
        jdbc.update("INSERT INTO student_dataset(user_id,dataset_id,dataset_name) VALUES (?,?,'活动卡')", owner, id);
        jdbc.update("INSERT INTO knowledge_dataset_configuration(dataset_id,configuration) VALUES (?,'{}')", id);
        jdbc.update("INSERT INTO student_dataset_document(user_id,dataset_id,document_id,file_name) VALUES (?,?,?,'活动卡.docx')",
                owner, id, document.toString());
        jdbc.update("""
                INSERT INTO knowledge_sync_job(id,kind,dataset_id,source_id,status)
                VALUES (gen_random_uuid(),'dataset',?,?,'READY'),
                       (gen_random_uuid(),'document',?,?,'READY')
                """, id, id, id, document.toString());
        jdbc.update("""
                INSERT INTO knowledge_document_content(document_id,dataset_id,content)
                VALUES (?,?,'{"segments":[{"content":"四号展厅"}]}')
                """, document.toString(), id);

        String first = versions.documentRevision(dataset, document, owner);
        assertThat(first).hasSize(64);
        // 生成列与规范 JSONB 的 UTF-8 摘要保持一致。
        assertThat(jdbc.queryForObject("""
                SELECT content_digest=encode(sha256(convert_to(content::text,'UTF8')),'hex') AND has_segments
                FROM knowledge_document_content WHERE document_id=?
                """, Boolean.class, document.toString())).isTrue();
        jdbc.update("UPDATE knowledge_document_content SET content='{}'::jsonb WHERE document_id=?", document.toString());
        assertThatThrownBy(() -> versions.documentRevision(dataset, document, owner)).isInstanceOf(BusinessException.class);
        jdbc.update("""
                UPDATE knowledge_document_content SET content='{"segments":[{"content":"四号展厅"}]}'
                WHERE document_id=?
                """, document.toString());
        assertThat(versions.documentRevision(dataset, document, owner)).isEqualTo(first);
        assertThat(versions.readableRevision(dataset, owner)).hasSize(64);
        assertThatThrownBy(() -> versions.documentRevision(dataset, document, UUID.randomUUID()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> versions.documentRevision(UUID.randomUUID(), document, owner))
                .isInstanceOf(BusinessException.class);

        // 同库的另一份文件解析失败。单篇读取继续可用，全库检索和失败文档仍然被拒绝。
        jdbc.update("INSERT INTO student_dataset_document(user_id,dataset_id,document_id,file_name) VALUES (?,?,?,'bad.pdf')",
                owner, id, other.toString());
        jdbc.update("""
                INSERT INTO knowledge_sync_job(id,kind,dataset_id,source_id,status)
                VALUES (gen_random_uuid(),'document',?,?,'FAILED')
                """, id, other.toString());
        assertThat(versions.documentRevision(dataset, document, owner)).isEqualTo(first);
        assertThatThrownBy(() -> versions.documentRevision(dataset, other, owner)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> versions.readableRevision(dataset, owner)).isInstanceOf(BusinessException.class);
        jdbc.update("UPDATE knowledge_document_content SET revision=revision+1 WHERE document_id=?", document.toString());
        assertThat(versions.documentRevision(dataset, document, owner)).isNotEqualTo(first);
        jdbc.update("UPDATE knowledge_dataset_configuration SET rebuilding=true WHERE dataset_id=?", id);
        assertThatThrownBy(() -> versions.documentRevision(dataset, document, owner)).isInstanceOf(BusinessException.class);
    }

    @Test void gradingCorpusRequiresReadySharedEvidenceAndOwnerTeacherCanMaintainIt() {
        var corpus = new KnowledgeGradingCorpus(jdbc);
        var request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            request.setAttribute(RequestIdentity.ATTRIBUTE, new RequestIdentity(owner, RoleConstants.ROLE_TEACHER, null));
            var dataset = create(true);
            String id = dataset.getDatasetId();
            UUID uuid = UUID.fromString(id);
            assertThat(service.listAvailableDatasets(owner, null)).extracting(v -> v.isManageable()).containsExactly(true);
            assertThat(service.listAvailableDatasets(UUID.randomUUID(), null)).extracting(v -> v.isManageable()).containsExactly(false);
            assertThatThrownBy(() -> corpus.revision(uuid)).isInstanceOf(BusinessException.class);

            var document = service.uploadDocument(owner, id, file());
            readyDataset();
            assertThatThrownBy(() -> corpus.revision(uuid)).isInstanceOf(BusinessException.class);
            store.finishIndex(store.claim(), 1L, null);
            String pinned = corpus.revision(uuid);
            assertThat(pinned).matches("[0-9a-f]{64}");
            assertThat(corpus.revision(uuid)).isEqualTo(pinned);
            request.setAttribute(RequestIdentity.ATTRIBUTE, new RequestIdentity(owner, RoleConstants.ROLE_STUDENT, null));
            assertThat(service.listAvailableDatasets(owner, null)).extracting(v -> v.isManageable()).containsExactly(false);
            assertThatThrownBy(() -> service.deleteDocument(owner, id, document.getDocumentId()))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("无权");
            assertThat(corpus.revision(uuid)).isEqualTo(pinned);

            request.setAttribute(RequestIdentity.ATTRIBUTE, new RequestIdentity(owner, RoleConstants.ROLE_TEACHER, null));
            service.rebuildDataset(owner, id);
            assertThatThrownBy(() -> corpus.revision(uuid)).isInstanceOf(BusinessException.class);
            readyDataset();
            store.finishIndex(store.claim(), 2L, null);
            assertThat(corpus.revision(uuid)).isNotEqualTo(pinned);
            assertThatThrownBy(() -> corpus.revision(UUID.fromString(create().getDatasetId()))).isInstanceOf(BusinessException.class);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test void uploadTransactionRollsBackMetadataAndBytesIfQueueInsertFails() {
        var dataset = create();
        jdbc.execute("ALTER TABLE knowledge_sync_job ADD CONSTRAINT test_reject_doc CHECK(kind <> 'document')");
        assertThatThrownBy(() -> service.uploadDocument(owner, dataset.getDatasetId(), file())).isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM student_dataset_document", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_document_archive", Integer.class)).isZero();
        assertThat(store.forDataset(dataset.getDatasetId())).hasSize(1);
    }

    @Test void parentFinishesBeforeUploadAndFailedSyncCanRetryWithoutNewDocument() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file());
        readyDataset();
        store.fail(store.claim(), "文档索引失败");
        assertThat(store.find("document", document.getDocumentId()).status()).isEqualTo("FAILED");
        assertThat(store.find("document", document.getDocumentId()).error()).isEqualTo("文档索引失败");
        service.retryDocument(owner, dataset.getDatasetId(), document.getDocumentId());
        var retry = store.claim();
        assertThat(retry.sourceId()).isEqualTo(document.getDocumentId());
        assertThat(store.content(retry).path("originalText").asText()).isEqualTo("platform original");
        assertThat(store.finishIndex(retry, null, null)).isTrue();
        assertThat(service.listUploadRecords(owner, dataset.getDatasetId()).get(0).getSyncStatus()).isEqualTo("READY");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM student_dataset_document", Integer.class)).isEqualTo(1);
        assertThat(archive.original(dataset.getDatasetId(), document.getDocumentId())).isPresent();
        service.assertReadableBatch(owner, List.of(dataset.getDatasetId()));
    }

    @Test void staleResponseCannotUndoDeleteAndDeletionBlocksNewRuns() {
        var dataset = create();
        service.uploadDocument(owner, dataset.getDatasetId(), file()); readyDataset();
        var existing = store.claim(); store.finishIndex(existing, null, null);
        var document = service.uploadDocument(owner, dataset.getDatasetId(), file());
        var inFlight = store.claim();
        service.deleteDocument(owner, dataset.getDatasetId(), document.getDocumentId());
        store.finishIndex(inFlight, null, null);
        assertThat(store.find("document", document.getDocumentId()).status()).isEqualTo("DELETING");
        assertThat(archive.original(dataset.getDatasetId(), document.getDocumentId())).isEmpty();
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(dataset.getDatasetId()))).isInstanceOf(BusinessException.class);
        var deletion = store.claim(); store.finishIndex(deletion, null, null);
        service.assertReadableBatch(owner, List.of(dataset.getDatasetId()));
    }

    @Test void expiredLeaseRecoversAndOldWorkerCannotReleaseNewLease() {
        var dataset = create(); var first = store.claim(); assertThat(store.claim()).isNull();
        jdbc.update("UPDATE knowledge_sync_job SET lease_until=now()-interval '1 minute'");
        var second = store.claim(); assertThat(second.leaseId()).isNotEqualTo(first.leaseId());
        store.finishIndex(first, null, null);
        assertThat(store.find("dataset", dataset.getDatasetId()).leaseId()).isEqualTo(second.leaseId());
        store.finishIndex(second, null, null);
        assertThat(store.find("dataset", dataset.getDatasetId()).status()).isEqualTo("READY");
    }

    @Test void onlyOneWorkerClaimsSameJob() throws Exception {
        create(); var executor = Executors.newFixedThreadPool(4);
        try {
            var futures = new ArrayList<Future<KnowledgeSyncStore.Job>>();
            for (int i=0; i<4; i++) futures.add(executor.submit(store::claim));
            int claimed=0; for (var future:futures) if(future.get(5, TimeUnit.SECONDS)!=null) claimed++;
            assertThat(claimed).isEqualTo(1);
        } finally { executor.shutdownNow(); }
    }

    @Test void rebuildPreservesOriginalsAndFencesAnOldResponseUntilEveryDocumentIsReady() {
        var dataset = create();
        var first = service.uploadDocument(owner, dataset.getDatasetId(), file());
        var second = service.uploadDocument(owner, dataset.getDatasetId(), file());
        readyDataset();
        var inFlight = store.claim();
        service.rebuildDataset(owner, dataset.getDatasetId());
        store.finishIndex(inFlight, null, null);
        assertThat(store.find("document", inFlight.sourceId()).status()).isEqualTo("PENDING");
        assertThat(configurations.get(dataset.getDatasetId()).generation()).isEqualTo(2);
        assertThat(service.getSettings(owner, dataset.getDatasetId()).totalDocuments()).isEqualTo(2);
        assertThat(archive.original(dataset.getDatasetId(), first.getDocumentId())).isPresent();
        assertThat(archive.original(dataset.getDatasetId(), second.getDocumentId())).isPresent();
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(dataset.getDatasetId()))).isInstanceOf(BusinessException.class);
        var parent = store.claim(); store.finishIndex(parent, null, null);
        var doc = store.claim(); store.finishIndex(doc, null, null);
        assertThat(configurations.get(dataset.getDatasetId()).rebuilding()).isTrue();
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(dataset.getDatasetId()))).isInstanceOf(BusinessException.class);
        var last = store.claim(); store.finishIndex(last, null, null);
        assertThat(configurations.get(dataset.getDatasetId()).rebuilding()).isFalse();
        service.assertReadableBatch(owner, List.of(dataset.getDatasetId()));
        assertThat(service.listUploadRecords(owner, dataset.getDatasetId())).extracting(d -> d.getDocumentId())
                .containsExactlyInAnyOrder(first.getDocumentId(), second.getDocumentId());
    }

    @Test void savesOnlyTheIndexTechniqueAndModelBindingForRebuild() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file());
        UUID embedding = UUID.randomUUID();
        when(models.resolve("text-embedding", embedding)).thenReturn(new com.agent.training.model.dto.PlatformModelBinding(
                embedding, "text-embedding", "platform/provider", "embedding-v3"));
        var settings = new com.agent.training.resource.dto.KnowledgeDatasetSettings(); settings.setEmbeddingModelId(embedding);
        service.saveSettings(owner, dataset.getDatasetId(), settings);
        var config = store.find("document", document.getDocumentId()).payload().path("configuration");
        assertThat(config.path("indexingTechnique").asText()).isEqualTo("high_quality");
        assertThat(config.path("embeddingModelId").asText()).isEqualTo(embedding.toString());
        assertThat(config.size()).isEqualTo(2);
        assertThat(service.getSettings(owner, dataset.getDatasetId()).settings().getEmbeddingModelId()).isEqualTo(embedding);
    }

    @Test void missingOriginalRejectsRebuildWithoutChangingGenerationOrJobs() {
        var dataset = create(); service.uploadDocument(owner, dataset.getDatasetId(), file());
        jdbc.update("DELETE FROM knowledge_document_archive WHERE dataset_id=?", dataset.getDatasetId());
        assertThatThrownBy(() -> service.rebuildDataset(owner, dataset.getDatasetId())).isInstanceOf(BusinessException.class);
        assertThat(configurations.get(dataset.getDatasetId()).generation()).isEqualTo(1);
        assertThat(store.forDataset(dataset.getDatasetId())).allMatch(job -> job.revision() == 1);
    }

    @Test void rebuildAndConfigurationChangesRequireOwnership() {
        var dataset = create(); var other = UUID.randomUUID();
        assertThatThrownBy(() -> service.rebuildDataset(other, dataset.getDatasetId())).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.saveSettings(other, dataset.getDatasetId(), new com.agent.training.resource.dto.KnowledgeDatasetSettings())).isInstanceOf(BusinessException.class);
        assertThat(configurations.get(dataset.getDatasetId()).generation()).isEqualTo(1);
    }

    @Test void duplicateRebuildDoesNotSkipGenerations() throws Exception {
        var dataset = create(); var executor = Executors.newFixedThreadPool(2);
        try {
            var results = new ArrayList<Future<Boolean>>();
            for (int i=0; i<2; i++) results.add(executor.submit(() -> {
                try { service.rebuildDataset(owner, dataset.getDatasetId()); return true; }
                catch (BusinessException expected) { return false; }
            }));
            int accepted = 0; for (var result : results) if (result.get(10, TimeUnit.SECONDS)) accepted++;
            assertThat(accepted).isEqualTo(1);
            assertThat(configurations.get(dataset.getDatasetId()).generation()).isEqualTo(2);
        } finally { executor.shutdownNow(); }
    }

    @Test void rebuildFailureCanRetryAllDocumentsWithoutLosingProgressOrOriginals() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file());
        service.rebuildDataset(owner, dataset.getDatasetId()); readyDataset();
        var work = store.claim(); store.fail(work, "safe error");
        assertThat(service.listAvailableDatasets(owner, null).get(0).getSyncStatus()).isEqualTo("FAILED");
        service.retryDataset(owner, dataset.getDatasetId());
        assertThat(store.find("document", document.getDocumentId()).status()).isEqualTo("PENDING");
        var retry = store.claim(); store.finishIndex(retry, null, null);
        assertThat(configurations.get(dataset.getDatasetId()).rebuilding()).isFalse();
        assertThat(archive.original(dataset.getDatasetId(), document.getDocumentId())).isPresent();
    }

    @Test void missingIndexConfigurationDoesNotGrantDatasetAccess() {
        String missing = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO student_dataset(user_id,dataset_id,dataset_name) VALUES (?,?,?)", owner, missing, "配置缺失");
        assertThat(service.listAvailableDatasets(owner, null)).isEmpty();
        assertThatThrownBy(() -> service.uploadDocument(owner, missing, file())).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(missing))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(models);
    }

    private UUID segmentOf(String dataset, String document) {
        return UUID.fromString(contents.find(dataset, document).value().at("/segments/0/id").asText());
    }

    @Test void indexingModelRevisionParticipatesInFrozenEvidence() {
        var dataset = create();
        var document = service.uploadDocument(owner, dataset.getDatasetId(), file());
        readyDataset();
        var work = store.claim();
        assertThat(store.finishIndex(work, 17L, null)).isTrue();
        var corpus = new KnowledgeGradingCorpus(jdbc);
        var before = corpus.documentRevision(dataset.getId(), document.getId(), owner);
        jdbc.update("UPDATE knowledge_sync_job SET model_revision=18 WHERE id=?", work.id());
        assertThat(corpus.documentRevision(dataset.getId(), document.getId(), owner)).isNotEqualTo(before);
    }

    @Test void lateIndexCannotCrossRebuildOrDelete() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file());
        String id = dataset.getDatasetId(), doc = document.getDocumentId();
        readyDataset(); var inFlight = store.claim(); service.rebuildDataset(owner, id);
        var stale = json.createObjectNode().put("originalText", "stale");
        stale.putArray("segments");
        assertThat(store.finishIndex(inFlight, null, stale)).isFalse();
        assertThat(contents.find(id, doc).value().path("originalText").asText()).isEqualTo("platform original");
        readyDataset(); var current = store.claim(); service.deleteDocument(owner, id, doc);
        assertThat(store.finishIndex(current, null, stale)).isFalse();
        assertThatThrownBy(() -> contentService.read(owner, id, doc, 1, 20)).isInstanceOf(BusinessException.class);
    }

    @Test void contentEditCommitsWithRebuildAndSurvivesOfflineReadAndRetry() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file());
        String id = dataset.getDatasetId(), doc = document.getDocumentId(); var segment = segmentOf(id, doc);
        readyDataset(); store.finishIndex(store.claim(), null, null);
        contentService.edit(owner, id, doc, segment, new KnowledgeContentService.Edit(1, "edited marker", false));
        var view = contentService.read(owner, id, doc, 1, 20);
        assertThat(view.revision()).isEqualTo(2);
        assertThat(view.originalText()).isEqualTo("platform original");
        assertThat(view.text()).isEqualTo("edited marker");
        assertThat(contents.preview(id, doc, 1, 20).getItems()).isEqualTo(view.segments().getItems());
        assertThat(contents.preview(id, doc, Integer.MAX_VALUE, 20).getItems()).isEmpty();
        assertThat(contents.find(id, doc).value().path("segments").get(0).path("enabled").asBoolean()).isFalse();
        assertThat(configurations.get(id).generation()).isEqualTo(2);
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(id))).isInstanceOf(BusinessException.class);
        readyDataset();
        store.fail(store.claim(), "索引暂时不可用");
        assertThat(contentService.read(owner, id, doc, 1, 20).text()).isEqualTo("edited marker");
        service.retryDataset(owner, id);
        var retry = store.claim();
        assertThat(store.content(retry).at("/segments/0/content").asText()).isEqualTo("edited marker");
        store.finishIndex(retry, null, null);
        service.assertReadableBatch(owner, List.of(id));
    }

    @Test void rejectedEditsRollBackContentAndStaleParseCannotReplaceIt() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file());
        String id = dataset.getDatasetId(), doc = document.getDocumentId(); var segment = segmentOf(id, doc);
        readyDataset(); var old = store.claim(); store.finishIndex(old, null, null);
        for (var invalid : new KnowledgeContentService.Edit[]{
                new KnowledgeContentService.Edit(1, null, null),
                new KnowledgeContentService.Edit(1, " ", null),
                new KnowledgeContentService.Edit(1, "x".repeat(4001), null)}) {
            assertThatThrownBy(() -> contentService.edit(owner, id, doc, segment, invalid))
                    .isInstanceOf(BusinessException.class);
        }
        var edit = new KnowledgeContentService.Edit(1, "accepted", null);
        assertThatThrownBy(() -> contentService.edit(UUID.randomUUID(), id, doc, segment, edit)).isInstanceOf(BusinessException.class);
        assertThat(contents.find(id, doc).revision()).isEqualTo(1);
        contentService.edit(owner, id, doc, segment, edit);
        assertThatThrownBy(() -> contentService.edit(owner, id, doc, segment, edit)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> contentService.edit(owner, id, doc, segment,
                new KnowledgeContentService.Edit(2, "blocked while rebuilding", null))).isInstanceOf(BusinessException.class);
        assertThat(store.finishIndex(old, null, null)).isFalse();
        assertThat(contents.find(id, doc).revision()).isEqualTo(2);
        assertThat(contentService.read(owner, id, doc, 1, 20).text()).isEqualTo("accepted");
        service.deleteDocument(owner, id, doc);
        assertThatThrownBy(() -> contentService.read(owner, id, doc, 1, 20)).isInstanceOf(BusinessException.class);
    }

    @Test void editedChunksSurviveIndexSettingsChanges() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file());
        String id = dataset.getDatasetId(), doc = document.getDocumentId(); var segment = segmentOf(id, doc);
        readyDataset(); store.finishIndex(store.claim(), null, null);
        contentService.edit(owner, id, doc, segment, new KnowledgeContentService.Edit(1, "edited", null));
        readyDataset(); store.finishIndex(store.claim(), null, null);
        var settings = service.getSettings(owner, id).settings();
        settings.setIndexingTechnique("high_quality");
        var embedding = UUID.randomUUID();
        settings.setEmbeddingModelId(embedding);
        when(models.resolve("text-embedding", embedding)).thenReturn(
                new com.agent.training.model.dto.PlatformModelBinding(embedding, "text-embedding", "platform", "test", 3L));
        service.saveSettings(owner, id, settings);
        assertThat(contents.find(id, doc).revision()).isEqualTo(2);
        readyDataset(); store.finishIndex(store.claim(), null, null);
        assertThat(configurations.get(id).generation()).isEqualTo(3);
        assertThat(contentService.read(owner, id, doc, 1, 20).text()).isEqualTo("edited");
    }

}
