package com.agent.training.dify.knowledge;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.constant.RoleConstants;
import com.agent.training.dify.archive.KnowledgeDocumentArchive;
import com.agent.training.dify.dto.CreateStudentDatasetRequest;
import com.agent.training.dify.entity.StudentDataset;
import com.agent.training.dify.mapper.StudentDatasetMapper;
import com.agent.training.dify.mapper.StudentDatasetDocumentMapper;
import com.agent.training.dify.service.impl.StudentKnowledgeDatasetServiceImpl;
import com.agent.training.common.exception.BusinessException;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.dify.infra.app.knowledge.dataset.client.DifyAppDatasetClient;
import com.dify.infra.app.knowledge.document.client.DifyAppDocumentClient;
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
    private DifyKnowledgeRuntimeClient runtime;
    private KnowledgeSynchronizer worker;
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
        archive = new KnowledgeDocumentArchive(jdbc);
        models = mock(com.agent.training.model.client.PlatformModelClient.class);
        configurations = new KnowledgeConfigurationStore(jdbc, json);
        contents = new KnowledgeContentStore(jdbc, json);
        context = new AnnotationConfigApplicationContext(); context.register(TxConfig.class);
        context.registerBean(PlatformTransactionManager.class, () -> new JdbcTransactionManager(ds));
        context.registerBean(KnowledgeSyncStore.class, () -> new KnowledgeSyncStore(jdbc, json, new KnowledgeContentStore(jdbc, json)));
        context.registerBean(StudentKnowledgeDatasetServiceImpl.class, () -> new StudentKnowledgeDatasetServiceImpl(
                sessions.getMapper(StudentDatasetMapper.class), sessions.getMapper(StudentDatasetDocumentMapper.class),
                archive, context.getBean(KnowledgeSyncStore.class), json, configurations, models, new KnowledgeContentStore(jdbc, json)));
        context.registerBean(KnowledgeContentService.class, () -> new KnowledgeContentService(contents, configurations,
                context.getBean(KnowledgeSyncStore.class), context.getBean(StudentKnowledgeDatasetServiceImpl.class)));
        context.refresh(); store = context.getBean(KnowledgeSyncStore.class);
        contentService = context.getBean(KnowledgeContentService.class);
        service = context.getBean(StudentKnowledgeDatasetServiceImpl.class);
        runtime = mock(DifyKnowledgeRuntimeClient.class);
        lenient().when(runtime.content(any())).thenReturn(json.createObjectNode().put("originalText", "platform original").put("docForm", "text_model").set("segments", json.createArrayNode()));
        worker = new KnowledgeSynchronizer(store, archive, runtime, json);
    }
    @AfterEach void cleanup() {
        if (worker != null) worker.close();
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
        var settings = new com.agent.training.dify.dto.KnowledgeDatasetSettings(); settings.setIndexingTechnique("economy");
        request.setSettings(settings);
        request.setSharedForGrading(sharedForGrading);
        return service.createDataset(owner, request);
    }
    private MockMultipartFile file() { return new MockMultipartFile("file", "notes.txt", "text/plain", "platform original".getBytes(StandardCharsets.UTF_8)); }
    private void due() { jdbc.update("UPDATE knowledge_sync_job SET retry_at=now()-interval '1 second'"); }
    private void readyDataset() {
        var job = store.claim(); assertThat(job.kind()).isEqualTo("dataset"); store.finish(job, UUID.randomUUID().toString(), "READY", null);
    }

    @Test void offlineSaveKeepsOriginalAndStableGraphIds() throws Exception {
        var dataset = create();
        var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        assertThat(archive.original(dataset.getDatasetId(), document.getDocumentId()).orElseThrow().contents()).isEqualTo(file().getBytes());
        assertThat(service.listAvailableDatasets(owner, null)).extracting(v -> v.getId()).contains(dataset.getDatasetId());
        assertThat(service.listUploadRecords(owner, dataset.getDatasetId())).extracting(v -> v.getSyncStatus()).containsExactly("PENDING");
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(dataset.getDatasetId()))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(models, runtime);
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

            var document = service.uploadDocument(owner, id, file(), null);
            readyDataset();
            assertThatThrownBy(() -> corpus.revision(uuid)).isInstanceOf(BusinessException.class);
            var parsed = json.createObjectNode().put("stage", "SEGMENTED").put("originalText", "evidence").put("docForm", "text_model");
            parsed.putArray("segments");
            store.finishWithContent(store.claim(), "runtime-doc", "READY", null, parsed);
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
            store.finishWithContent(store.claim(), "runtime-doc-v2", "READY", null, parsed);
            assertThat(corpus.revision(uuid)).isNotEqualTo(pinned);
            assertThatThrownBy(() -> corpus.revision(UUID.fromString(create().getDatasetId()))).isInstanceOf(BusinessException.class);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test void uploadTransactionRollsBackMetadataAndBytesIfQueueInsertFails() {
        var dataset = create();
        jdbc.execute("ALTER TABLE knowledge_sync_job ADD CONSTRAINT test_reject_doc CHECK(kind <> 'document')");
        assertThatThrownBy(() -> service.uploadDocument(owner, dataset.getDatasetId(), file(), null)).isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM student_dataset_document", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_document_archive", Integer.class)).isZero();
        assertThat(store.forDataset(dataset.getDatasetId())).hasSize(1);
    }

    @Test void parentFinishesBeforeUploadAndFailedSyncCanRetryWithoutNewDocument() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        readyDataset();
        when(runtime.synchronize(any(), any())).thenThrow(new IllegalStateException("upstream-secret"));
        worker.synchronizeNext();
        assertThat(store.find("document", document.getDocumentId()).status()).isEqualTo("FAILED");
        assertThat(store.find("document", document.getDocumentId()).error()).doesNotContain("upstream-secret");
        service.retryDocument(owner, dataset.getDatasetId(), document.getDocumentId());
        doReturn(json.createObjectNode().put("runtime_id", "copy-1").put("status", "INDEXING")).when(runtime).synchronize(any(), any());
        worker.synchronizeNext();
        due(); when(runtime.status(any())).thenReturn(json.createObjectNode().put("runtime_id", "copy-1").put("status", "READY"));
        worker.synchronizeNext();
        assertThat(store.find("document", document.getDocumentId()).runtimeId()).isEqualTo("copy-1");
        assertThat(service.listUploadRecords(owner, dataset.getDatasetId()).get(0).getIndexingStatus()).isEqualTo("completed");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM student_dataset_document", Integer.class)).isEqualTo(1);
        assertThat(archive.original(dataset.getDatasetId(), document.getDocumentId())).isPresent();
        service.assertReadableBatch(owner, List.of(dataset.getDatasetId()));
    }

    @Test void staleResponseCannotUndoDeleteAndDeletionBlocksNewRuns() {
        var dataset = create();
        service.uploadDocument(owner, dataset.getDatasetId(), file(), null); readyDataset();
        var existing = store.claim(); store.finish(existing, "existing-copy", "READY", null);
        var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        var inFlight = store.claim();
        service.deleteDocument(owner, dataset.getDatasetId(), document.getDocumentId());
        store.finish(inFlight, "late-copy", "READY", null);
        assertThat(store.find("document", document.getDocumentId()).status()).isEqualTo("DELETING");
        assertThat(archive.original(dataset.getDatasetId(), document.getDocumentId())).isEmpty();
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(dataset.getDatasetId()))).isInstanceOf(BusinessException.class);
        var deletion = store.claim(); store.finish(deletion, "late-copy", "DELETED", null);
        service.assertReadableBatch(owner, List.of(dataset.getDatasetId()));
    }

    @Test void expiredLeaseRecoversAndOldWorkerCannotReleaseNewLease() {
        var dataset = create(); var first = store.claim(); assertThat(store.claim()).isNull();
        jdbc.update("UPDATE knowledge_sync_job SET lease_until=now()-interval '1 minute'");
        var second = store.claim(); assertThat(second.leaseId()).isNotEqualTo(first.leaseId());
        store.finish(first, "stale", "READY", null);
        assertThat(store.find("dataset", dataset.getDatasetId()).leaseId()).isEqualTo(second.leaseId());
        store.finish(second, "current", "READY", null);
        assertThat(store.runtimeId("dataset", dataset.getDatasetId())).isEqualTo("current");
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
        var first = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        var second = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        readyDataset();
        var inFlight = store.claim();
        service.rebuildDataset(owner, dataset.getDatasetId());
        store.finish(inFlight, "stale-copy", "READY", null);
        assertThat(store.find("document", inFlight.sourceId()).status()).isEqualTo("PENDING");
        assertThat(configurations.get(dataset.getDatasetId()).generation()).isEqualTo(2);
        assertThat(service.getSettings(owner, dataset.getDatasetId()).totalDocuments()).isEqualTo(2);
        assertThat(archive.original(dataset.getDatasetId(), first.getDocumentId())).isPresent();
        assertThat(archive.original(dataset.getDatasetId(), second.getDocumentId())).isPresent();
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(dataset.getDatasetId()))).isInstanceOf(BusinessException.class);
        var parent = store.claim(); store.finish(parent, "dataset-g2", "READY", null);
        var doc = store.claim(); store.finish(doc, "doc-g2-1", "READY", null);
        assertThat(configurations.get(dataset.getDatasetId()).rebuilding()).isTrue();
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(dataset.getDatasetId()))).isInstanceOf(BusinessException.class);
        var last = store.claim(); store.finish(last, "doc-g2-2", "READY", null);
        assertThat(configurations.get(dataset.getDatasetId()).rebuilding()).isFalse();
        service.assertReadableBatch(owner, List.of(dataset.getDatasetId()));
        assertThat(service.listUploadRecords(owner, dataset.getDatasetId())).extracting(d -> d.getDocumentId())
                .containsExactlyInAnyOrder(first.getDocumentId(), second.getDocumentId());
    }

    @Test void saveConfigurationRebuildsFilesWithNewProcessingAndExplicitModelBinding() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        UUID embedding = UUID.randomUUID();
        when(models.resolve("text-embedding", embedding)).thenReturn(new com.agent.training.model.dto.PlatformModelBinding(
                embedding, "text-embedding", "platform/provider", "embedding-v3"));
        var settings = new com.agent.training.dify.dto.KnowledgeDatasetSettings(); settings.setEmbeddingModelId(embedding);
        settings.setTopK(7); settings.getProcessing().setProcessRuleMode("custom");
        settings.getProcessing().setMaxTokens(320); settings.getProcessing().setChunkOverlap(30);
        service.saveSettings(owner, dataset.getDatasetId(), settings);
        var config = store.find("document", document.getDocumentId()).payload().path("configuration");
        assertThat(config.path("embedding_model").asText()).isEqualTo("embedding-v3");
        assertThat(config.path("embedding_model_provider").asText()).isEqualTo("platform/provider");
        assertThat(config.path("process_rule").path("rules").path("segmentation").path("max_tokens").asInt()).isEqualTo(320);
        assertThat(config.path("retrieval_model").path("top_k").asInt()).isEqualTo(7);
        assertThat(service.getSettings(owner, dataset.getDatasetId()).settings().getEmbeddingModelId()).isEqualTo(embedding);
    }

    @Test void missingOriginalRejectsRebuildWithoutChangingGenerationOrJobs() {
        var dataset = create(); service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        jdbc.update("DELETE FROM knowledge_document_archive WHERE dataset_id=?", dataset.getDatasetId());
        assertThatThrownBy(() -> service.rebuildDataset(owner, dataset.getDatasetId())).isInstanceOf(BusinessException.class);
        assertThat(configurations.get(dataset.getDatasetId()).generation()).isEqualTo(1);
        assertThat(store.forDataset(dataset.getDatasetId())).allMatch(job -> job.revision() == 1);
    }

    @Test void rebuildAndConfigurationChangesRequireOwnership() {
        var dataset = create(); var other = UUID.randomUUID();
        assertThatThrownBy(() -> service.rebuildDataset(other, dataset.getDatasetId())).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.saveSettings(other, dataset.getDatasetId(), new com.agent.training.dify.dto.KnowledgeDatasetSettings())).isInstanceOf(BusinessException.class);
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
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        service.rebuildDataset(owner, dataset.getDatasetId()); readyDataset();
        var work = store.claim(); store.finish(work, null, "FAILED", "safe error");
        assertThat(service.listAvailableDatasets(owner, null).get(0).getSyncStatus()).isEqualTo("FAILED");
        service.retryDataset(owner, dataset.getDatasetId());
        assertThat(store.find("document", document.getDocumentId()).status()).isEqualTo("PENDING");
        var retry = store.claim(); store.finish(retry, "recovered", "READY", null);
        assertThat(configurations.get(dataset.getDatasetId()).rebuilding()).isFalse();
        assertThat(archive.original(dataset.getDatasetId(), document.getDocumentId())).isPresent();
    }

    @Test void legacyResourcesAreNotImplicitlyAdopted() {
        String legacy = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO student_dataset(user_id,dataset_id,dataset_name) VALUES (?,?,?)", owner, legacy, "历史库");
        assertThat(service.listAvailableDatasets(owner, null)).isEmpty();
        assertThatThrownBy(() -> service.uploadDocument(owner, legacy, file(), null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(legacy))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(models, runtime);
    }

    private com.fasterxml.jackson.databind.node.ObjectNode parsed(UUID segment) {
        var content = json.createObjectNode().put("originalText", "platform original").put("docForm", "text_model");
        content.putArray("segments").addObject().put("id", segment.toString()).put("position", 1)
                .put("content", "platform original").put("enabled", true).putArray("children");
        return content;
    }

    @Test void extractedBodyAndSegmentsAreRecoveredBeforeIndexReadyIncludingFailure() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        String id = dataset.getDatasetId(), doc = document.getDocumentId(); UUID segment = UUID.randomUUID();
        var extracted = parsed(segment).put("stage", "EXTRACTED"); extracted.putArray("segments");
        readyDataset();
        when(runtime.synchronize(any(), any())).thenReturn(json.createObjectNode().put("runtime_id", "copy").put("status", "INDEXING"));
        when(runtime.content(any())).thenReturn(extracted);
        worker.synchronizeNext();
        var first = contentService.read(owner, id, doc, 1, 20);
        assertThat(first.parseStage()).isEqualTo("EXTRACTED"); assertThat(first.syncStatus()).isEqualTo("INDEXING");
        assertThat(service.listAvailableDatasets(owner, null).get(0).getSyncStatus()).isEqualTo("INDEXING");
        assertThat(first.originalText()).isEqualTo("platform original"); assertThat(first.revision()).isEqualTo(1);
        assertThat(store.content(store.find("document", doc))).isNull();
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(id))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> contentService.edit(owner, id, doc, segment,
                new KnowledgeContentService.Edit(1, "premature", null, null, null))).isInstanceOf(BusinessException.class);
        // 重复的正文回执不增加版本；索引失败仍继续回收已完成的分段。
        due(); when(runtime.status(any())).thenReturn(json.createObjectNode().put("runtime_id", "copy").put("status", "INDEXING"));
        worker.synchronizeNext(); assertThat(contents.find(id, doc).revision()).isEqualTo(1);
        due(); when(runtime.status(any())).thenReturn(json.createObjectNode().put("runtime_id", "copy").put("status", "FAILED"));
        var segmented = parsed(segment).put("stage", "SEGMENTED"); when(runtime.content(any())).thenReturn(segmented);
        worker.synchronizeNext();
        var failed = contentService.read(owner, id, doc, 1, 20);
        assertThat(failed.parseStage()).isEqualTo("SEGMENTED"); assertThat(failed.syncStatus()).isEqualTo("FAILED");
        assertThat(service.listAvailableDatasets(owner, null).get(0).getSyncStatus()).isEqualTo("FAILED");
        assertThat(failed.revision()).isEqualTo(2); assertThat(failed.text()).isEqualTo("platform original");
        service.retryDocument(owner, id, doc);
        when(runtime.synchronize(any(), any())).thenAnswer(call -> {
            assertThat(((com.fasterxml.jackson.databind.JsonNode)call.getArgument(1)).path("platform_content")).isEqualTo(segmented);
            return json.createObjectNode().put("runtime_id", "copy").put("status", "READY");
        });
        worker.synchronizeNext(); service.assertReadableBatch(owner, List.of(id));
        assertThat(service.listAvailableDatasets(owner, null).get(0).getSyncStatus()).isEqualTo("READY");
        assertThat(contents.find(id, doc).revision()).isEqualTo(2);
    }

    @Test void missingParseResultIsNormalUntilIndexClaimsReady() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        readyDataset(); when(runtime.content(any())).thenReturn(null);
        when(runtime.synchronize(any(), any())).thenReturn(json.createObjectNode().put("runtime_id", "copy").put("status", "INDEXING"));
        worker.synchronizeNext(); assertThat(store.find("document", document.getDocumentId()).status()).isEqualTo("INDEXING");
        assertThat(contents.find(dataset.getDatasetId(), document.getDocumentId())).isNull();
        due(); when(runtime.status(any())).thenReturn(json.createObjectNode().put("runtime_id", "copy").put("status", "READY"));
        worker.synchronizeNext(); assertThat(store.find("document", document.getDocumentId()).status()).isEqualTo("FAILED");
    }

    @Test void latePartialAndCompleteParseResponsesCannotCrossRebuildOrDelete() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        String id = dataset.getDatasetId(), doc = document.getDocumentId();
        readyDataset(); var inFlight = store.claim(); service.rebuildDataset(owner, id);
        var extracted = parsed(UUID.randomUUID()).put("stage", "EXTRACTED"); extracted.putArray("segments");
        store.finishWithContent(inFlight, "stale", "INDEXING", null, extracted);
        assertThat(contents.find(id, doc)).isNull();
        readyDataset(); var current = store.claim(); service.deleteDocument(owner, id, doc);
        store.finishWithContent(current, "stale2", "FAILED", "index failure", parsed(UUID.randomUUID()));
        assertThat(contents.find(id, doc)).isNull();
    }

    @Test void contentEditCommitsWithRebuildAndSurvivesOfflineReadAndRetry() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        String id = dataset.getDatasetId(), doc = document.getDocumentId(); var segment = UUID.randomUUID();
        readyDataset(); store.finishWithContent(store.claim(), "copy", "READY", null, parsed(segment));
        contentService.edit(owner, id, doc, segment, new KnowledgeContentService.Edit(1, "edited marker", null, false, null));
        var view = contentService.read(owner, id, doc, 1, 20);
        assertThat(view.revision()).isEqualTo(2);
        assertThat(view.originalText()).isEqualTo("platform original");
        assertThat(view.text()).isEqualTo("edited marker");
        assertThat(contents.find(id, doc).value().path("segments").get(0).path("enabled").asBoolean()).isFalse();
        assertThat(configurations.get(id).generation()).isEqualTo(2);
        assertThatThrownBy(() -> service.assertReadableBatch(owner, List.of(id))).isInstanceOf(BusinessException.class);
        // 断网和失败不会丢失正文；重试载荷必须包含平台已编辑的快照。
        readyDataset(); when(runtime.synchronize(any(), any())).thenThrow(new IllegalStateException("offline"));
        worker.synchronizeNext(); assertThat(contentService.read(owner, id, doc, 1, 20).text()).isEqualTo("edited marker");
        service.retryDataset(owner, id);
        doAnswer(call -> {
            com.fasterxml.jackson.databind.JsonNode payload = call.getArgument(1);
            assertThat(payload.path("platform_content").path("segments").get(0).path("content").asText()).isEqualTo("edited marker");
            return json.createObjectNode().put("runtime_id", "new-copy").put("status", "READY");
        }).when(runtime).synchronize(any(), any());
        worker.synchronizeNext(); service.assertReadableBatch(owner, List.of(id));
        verify(runtime, never()).content(any());
    }

    @Test void rejectedEditsRollBackContentAndStaleParseCannotReplaceIt() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        String id = dataset.getDatasetId(), doc = document.getDocumentId(); var segment = UUID.randomUUID();
        readyDataset(); var old = store.claim(); store.finishWithContent(old, "copy", "READY", null, parsed(segment));
        var edit = new KnowledgeContentService.Edit(1, "accepted", null, null, null);
        assertThatThrownBy(() -> contentService.edit(UUID.randomUUID(), id, doc, segment, edit)).isInstanceOf(BusinessException.class);
        assertThat(contents.find(id, doc).revision()).isEqualTo(1);
        contentService.edit(owner, id, doc, segment, edit);
        assertThatThrownBy(() -> contentService.edit(owner, id, doc, segment, edit)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> contentService.edit(owner, id, doc, segment,
                new KnowledgeContentService.Edit(2, "blocked while rebuilding", null, null, null))).isInstanceOf(BusinessException.class);
        store.finishWithContent(old, "late", "READY", null, parsed(segment));
        assertThat(contents.find(id, doc).revision()).isEqualTo(2);
        assertThat(contentService.read(owner, id, doc, 1, 20).text()).isEqualTo("accepted");
        service.deleteDocument(owner, id, doc);
        assertThatThrownBy(() -> contentService.read(owner, id, doc, 1, 20)).isInstanceOf(BusinessException.class);
    }

    @Test void editedChunksSurviveRetrievalSettingsButBlockDestructiveReparse() {
        var dataset = create(); var document = service.uploadDocument(owner, dataset.getDatasetId(), file(), null);
        String id = dataset.getDatasetId(), doc = document.getDocumentId(); var segment = UUID.randomUUID();
        readyDataset(); store.finishWithContent(store.claim(), "copy", "READY", null, parsed(segment));
        contentService.edit(owner, id, doc, segment, new KnowledgeContentService.Edit(1, "edited", null, null, null));
        readyDataset(); store.finish(store.claim(), "edited-copy", "READY", null);
        var settings = service.getSettings(owner, id).settings(); settings.setTopK(8);
        service.saveSettings(owner, id, settings);
        assertThat(contents.find(id, doc).revision()).isEqualTo(2);
        readyDataset(); store.finish(store.claim(), "retrieval-copy", "READY", null);
        settings.getProcessing().setProcessRuleMode("custom"); settings.getProcessing().setMaxTokens(320);
        assertThatThrownBy(() -> service.saveSettings(owner, id, settings)).isInstanceOf(BusinessException.class);
        assertThat(configurations.get(id).generation()).isEqualTo(3);
        assertThat(contentService.read(owner, id, doc, 1, 20).text()).isEqualTo("edited");
    }

}
