package com.agent.training.dify.service.impl;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.constant.RoleConstants;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.archive.KnowledgeDocumentArchive;
import com.agent.training.dify.dto.CreateStudentDatasetRequest;
import com.agent.training.dify.dto.StudentDocumentUploadOptions;
import com.agent.training.dify.entity.StudentDataset;
import com.agent.training.dify.entity.StudentDatasetDocument;
import com.agent.training.dify.mapper.StudentDatasetDocumentMapper;
import com.agent.training.dify.mapper.StudentDatasetMapper;
import com.dify.infra.app.core.DifyAppApiException;
import com.dify.infra.app.knowledge.dataset.client.DifyAppDatasetClient;
import com.dify.infra.app.knowledge.dataset.dto.CreateDatasetRequest;
import com.dify.infra.app.knowledge.dataset.dto.Dataset;
import com.dify.infra.app.knowledge.document.dto.CreateDocumentByFileRequest;
import com.dify.infra.app.knowledge.document.client.DifyAppDocumentClient;
import com.dify.infra.app.knowledge.document.dto.Document;
import com.dify.infra.app.knowledge.document.dto.DocumentCreationResponse;
import com.dify.infra.app.knowledge.document.dto.IndexingStatus;
import com.dify.infra.app.knowledge.document.dto.IndexingStatusResponse;
import com.dify.infra.app.knowledge.document.dto.ProcessRule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;

class StudentKnowledgeDatasetServiceImplTest {

    private StudentDatasetMapper datasetMapper;
    private StudentDatasetDocumentMapper documentMapper;
    private DifyAppDatasetClient datasetClient;
    private DifyAppDocumentClient documentClient;
    private KnowledgeDocumentArchive archive;
    private StudentKnowledgeDatasetServiceImpl service;
    private com.agent.training.dify.knowledge.KnowledgeSyncStore sync;
    private com.agent.training.dify.knowledge.KnowledgeConfigurationStore configurations;
    private com.fasterxml.jackson.databind.node.ObjectNode storedConfiguration;
    private com.agent.training.model.client.PlatformModelClient models;
    private final com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();

    @BeforeEach
    void setUp() {
        datasetMapper = mock(StudentDatasetMapper.class);
        documentMapper = mock(StudentDatasetDocumentMapper.class);
        datasetClient = mock(DifyAppDatasetClient.class);
        documentClient = mock(DifyAppDocumentClient.class);
        archive = mock(KnowledgeDocumentArchive.class);
        sync = mock(com.agent.training.dify.knowledge.KnowledgeSyncStore.class);
        configurations = mock(com.agent.training.dify.knowledge.KnowledgeConfigurationStore.class);
        models = mock(com.agent.training.model.client.PlatformModelClient.class);
        when(models.resolve(eq("text-embedding"), any())).thenAnswer(inv -> new com.agent.training.model.dto.PlatformModelBinding(inv.getArgument(1), "text-embedding", "unit/provider", "unit-embedding"));
        storedConfiguration = json.createObjectNode();
        var document = storedConfiguration.putObject("document");
        document.put("indexing_technique", "high_quality").put("doc_form", "text_model").put("doc_language", "Chinese");
        document.putObject("process_rule").put("mode", "automatic");
        var retrieval = document.putObject("retrieval_model").put("search_method", "semantic_search").put("reranking_enable", false);
        retrieval.putObject("reranking_model").put("reranking_provider_name", "").put("reranking_model_name", "");
        when(configurations.get(any())).thenAnswer(inv -> new com.agent.training.dify.knowledge.KnowledgeConfigurationStore.Configuration(inv.getArgument(0), storedConfiguration, 1, false));
        service = new StudentKnowledgeDatasetServiceImpl(datasetMapper, documentMapper, archive, sync, json, configurations, models, mock(com.agent.training.dify.knowledge.KnowledgeContentStore.class));
    }

    private com.agent.training.dify.dto.KnowledgeDatasetSettings settings() {
        var result = new com.agent.training.dify.dto.KnowledgeDatasetSettings();
        result.setEmbeddingModelId(UUID.randomUUID());
        return result;
    }

    @Test
    void createDatasetRecordsStudentOwnership() {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        Dataset difyDataset = new Dataset();
        difyDataset.setId("dataset-1");
        difyDataset.setName("课程笔记");
        difyDataset.setDescription("我的课程资料");
        when(datasetClient.createDatasetBlocking(eq("kb-key"), any())).thenReturn(difyDataset);

        CreateStudentDatasetRequest request = new CreateStudentDatasetRequest();
        request.setSettings(settings()); request.setName("课程笔记");
        request.setDescription("我的课程资料");
        request.setSourceTaskId(taskId);

        StudentDataset created = service.createDataset(userId, request);

        assertThat(created.getDatasetId()).isEqualTo(created.getId().toString());
        verify(sync).enqueue(eq("dataset"), eq(created.getDatasetId()), eq(created.getDatasetId()), any());
        org.mockito.Mockito.verifyNoInteractions(datasetClient);
        assertThat(created.getUserId()).isEqualTo(userId);
        assertThat(created.getSourceTaskId()).isEqualTo(taskId);
        assertThat(created.getVisibility()).isEqualTo("PRIVATE");

        ArgumentCaptor<StudentDataset> captor = ArgumentCaptor.forClass(StudentDataset.class);
        verify(datasetMapper).insert(captor.capture());
        assertThat(captor.getValue().getId()).isNotNull();
        assertThat(captor.getValue().getDatasetName()).isEqualTo("课程笔记");
    }

    @Test
    void createDatasetRejectsNamesBeyondDifyLimitBeforeRemoteCall() {
        var request = new CreateStudentDatasetRequest();
        request.setSettings(settings()); request.setName("名".repeat(41));
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.createDataset(UUID.randomUUID(), request))
                .withMessageContaining("40");
        org.mockito.Mockito.verifyNoInteractions(datasetClient, datasetMapper);
    }

    @Test
    void longDisplayNameIsSavedLocallyWithoutRemoteNameRetry() {
        var request = new CreateStudentDatasetRequest();
        request.setSettings(settings()); request.setName("名".repeat(40));
        var created = service.createDataset(UUID.randomUUID(), request);
        assertThat(created.getDatasetName()).isEqualTo(request.getName());
        assertThat(created.getSyncStatus()).isEqualTo("PENDING");
        org.mockito.Mockito.verifyNoInteractions(datasetClient, documentClient);
    }

    @Test
    void runAuthorizationRejectsAnyDatasetMissingFromReadableBatch() {
        UUID userId = UUID.randomUUID();
        var readable = new StudentDataset();
        readable.setDatasetId("owned");
        when(datasetMapper.selectList(any())).thenReturn(List.of(readable));

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.assertReadableBatch(userId, List.of("owned", "private-or-unmapped")))
                .withMessageContaining("无权");
        verify(datasetMapper).selectList(any());
        org.mockito.Mockito.verifyNoInteractions(datasetClient, documentClient);
    }

    @Test
    void runAuthorizationAcceptsReadableDatasetsAndDeduplicatesReferences() {
        var owned = new StudentDataset();
        owned.setDatasetId("owned");
        var shared = new StudentDataset();
        shared.setDatasetId("shared");
        when(datasetMapper.selectList(any())).thenReturn(List.of(owned, shared));

        service.assertReadableBatch(UUID.randomUUID(), List.of("owned", "shared", "owned"));

        verify(datasetMapper).selectList(any());
        org.mockito.Mockito.verifyNoInteractions(datasetClient, documentClient);
    }

    @Test
    void differentOwnersCanUseSameDisplayNameWithoutDifyAvailability() {
        var request = new CreateStudentDatasetRequest(); request.setSettings(settings()); request.setName("课程资料");
        var first = service.createDataset(UUID.randomUUID(), request);
        var second = service.createDataset(UUID.randomUUID(), request);
        assertThat(first.getDatasetId()).isNotEqualTo(second.getDatasetId());
        assertThat(first.getDatasetName()).isEqualTo(second.getDatasetName());
        org.mockito.Mockito.verifyNoInteractions(datasetClient, documentClient);
    }

    @Test
    void createDatasetRejectsDuplicateNameOwnedBySameStudent() {
        UUID userId = UUID.randomUUID();
        StudentDataset existing = new StudentDataset();
        existing.setUserId(userId);
        existing.setDatasetId("dataset-old");
        existing.setDatasetName("课程笔记");
        when(datasetMapper.selectOne(any())).thenReturn(existing);

        CreateStudentDatasetRequest request = new CreateStudentDatasetRequest();
        request.setSettings(settings()); request.setName("课程笔记");

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.createDataset(userId, request))
                .withMessageContaining("同名 Dataset");
        verify(datasetClient, never()).createDatasetBlocking(any(), any());
    }

    @Test
    void uploadDocumentRejectsDatasetNotOwnedByUser() {
        UUID userId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.pdf", "application/pdf", "content".getBytes(StandardCharsets.UTF_8));
        when(datasetMapper.selectOne(any())).thenReturn(null);

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.uploadDocument(userId, "dataset-other", file, null))
                .withMessageContaining("无权");

        verify(documentClient, never()).createDocumentByFileBlocking(any(), any(), any(), any());
    }

    @Test
    void getIndexingStatusUpdatesDocumentRecord() {
        UUID userId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-1");
        dataset.setVisibility("PRIVATE");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);

        StudentDatasetDocument document = new StudentDatasetDocument();
        document.setId(UUID.randomUUID());
        document.setUserId(userId);
        document.setDatasetId("dataset-1");
        document.setBatch("batch-1");
        when(documentMapper.selectOne(any())).thenReturn(document);

        IndexingStatus status = new IndexingStatus();
        status.setId("doc-1");
        status.setIndexingStatus("completed");
        IndexingStatusResponse response = new IndexingStatusResponse();
        response.setData(List.of(status));
        when(documentClient.getIndexingStatusBlocking("kb-key", "dataset-1", "batch-1")).thenReturn(response);

        document.setDocumentId("doc-1"); document.setIndexingStatus("completed");
        when(sync.find("document", "doc-1")).thenReturn(new com.agent.training.dify.knowledge.KnowledgeSyncStore.Job(
                UUID.randomUUID(), "document", "doc-1", "dataset-1", json.createObjectNode(), "copy", 1, false, "READY", null, null));
        IndexingStatusResponse actual = service.getIndexingStatus(userId, "dataset-1", "batch-1");

        assertThat(actual.getData()).hasSize(1);
        verify(documentMapper, never()).updateById(any(StudentDatasetDocument.class));
    }

    @Test
    void listUploadRecordsChecksReadableDatasetAndOrdersByCreatedAt() {
        UUID userId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-1");
        dataset.setVisibility("PRIVATE");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);

        StudentDatasetDocument document = new StudentDatasetDocument();
        document.setDatasetId("dataset-1");
        document.setFileName("notes.pdf");
        when(documentMapper.selectList(any())).thenReturn(List.of(document));

        List<StudentDatasetDocument> records = service.listUploadRecords(userId, "dataset-1");

        assertThat(records).hasSize(1);
        verify(documentMapper).selectList(any());
    }

    @Test
    void deleteDatasetQueuesCleanupAndHidesLocalRecords() {
        UUID userId = UUID.randomUUID();
        UUID localDatasetId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setId(localDatasetId);
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-1");
        dataset.setVisibility("PRIVATE");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);

        service.deleteDataset(userId, "dataset-1");

        verify(sync).delete("dataset", "dataset-1", "dataset-1");
        org.mockito.Mockito.verifyNoInteractions(datasetClient);
        verify(documentMapper).delete(any());
        verify(datasetMapper).deleteById(localDatasetId);
    }

    @Test
    void studentCannotDeleteTeacherSharedDatasetEvenWhenListedAsOwner() {
        UUID userId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-shared");
        dataset.setVisibility("TEACHER_SHARED");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);

        // 模拟已登录的学生，确保断言命中共享知识库的角色限制。
        var request = new MockHttpServletRequest();
        request.setAttribute(RequestIdentity.ATTRIBUTE, new RequestIdentity(userId, RoleConstants.ROLE_STUDENT, null));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            assertThatExceptionOfType(BusinessException.class)
                    .isThrownBy(() -> service.deleteDataset(userId, "dataset-shared"))
                    .withMessageContaining("无权");
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }

        verify(datasetClient, never()).deleteDatasetBlocking(any(), any());
        org.mockito.Mockito.verifyNoInteractions(sync, documentMapper);
        verify(datasetMapper, never()).deleteById(any(UUID.class));
    }

    @Test
    void deleteDocumentQueuesCleanupAndHidesLocalRecord() {
        UUID userId = UUID.randomUUID();
        UUID localDocumentId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-1");
        dataset.setVisibility("PRIVATE");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);

        StudentDatasetDocument document = new StudentDatasetDocument();
        document.setId(localDocumentId);
        document.setUserId(userId);
        document.setDatasetId("dataset-1");
        document.setDocumentId("doc-1");
        when(documentMapper.selectOne(any())).thenReturn(document);

        service.deleteDocument(userId, "dataset-1", "doc-1");

        verify(sync).delete("document", "doc-1", "dataset-1");
        org.mockito.Mockito.verifyNoInteractions(documentClient);
        verify(documentMapper).deleteById(localDocumentId);
    }

    @Test
    void uploadDocumentSavesOriginalAndQueuesSyncWithoutDify() {
        UUID userId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-1");
        dataset.setVisibility("PRIVATE");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);

        Document difyDocument = new Document();
        difyDocument.setId("doc-1");
        difyDocument.setName("notes.pdf");
        difyDocument.setIndexingStatus("waiting");
        DocumentCreationResponse response = new DocumentCreationResponse();
        response.setDocument(difyDocument);
        response.setBatch("batch-1");
        when(documentClient.createDocumentByFileBlocking(eq("kb-key"), eq("dataset-1"), any(), any())).thenReturn(response);

        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.pdf", "application/pdf", "content".getBytes(StandardCharsets.UTF_8));

        StudentDatasetDocument created = service.uploadDocument(userId, "dataset-1", file, null);

        assertThat(created.getDocumentId()).isEqualTo(created.getId().toString());
        assertThat(created.getBatch()).isEqualTo(created.getDocumentId());
        assertThat(created.getSyncStatus()).isEqualTo("PENDING");
        assertThat(created.getIndexingStatus()).isEqualTo("waiting");
        ArgumentCaptor<StudentDatasetDocument> captor = ArgumentCaptor.forClass(StudentDatasetDocument.class);
        verify(documentMapper).insert(captor.capture());
        assertThat(captor.getValue().getId()).isNotNull();
        verify(archive).saveOriginal("dataset-1", created.getDocumentId(), "notes.pdf", "application/pdf",
                "content".getBytes(StandardCharsets.UTF_8));

        ArgumentCaptor<com.fasterxml.jackson.databind.JsonNode> requestCaptor = ArgumentCaptor.forClass(com.fasterxml.jackson.databind.JsonNode.class);
        verify(sync).enqueue(eq("document"), any(), eq("dataset-1"), requestCaptor.capture());
        org.mockito.Mockito.verifyNoInteractions(documentClient);
        CreateDocumentByFileRequest difyRequest = json.convertValue(requestCaptor.getValue().path("configuration"), CreateDocumentByFileRequest.class);
        assertThat(difyRequest.getDocForm()).isEqualTo("text_model");
        assertThat(difyRequest.getDocLanguage()).isEqualTo("Chinese");
        assertThat(difyRequest.getRetrievalModel()).isNotNull();
        assertThat(difyRequest.getRetrievalModel().getSearchMethod()).isEqualTo("semantic_search");
        assertThat(difyRequest.getRetrievalModel().getRerankingEnable()).isFalse();
        assertThat(difyRequest.getRetrievalModel().getRerankingModel()).isNotNull();
        assertThat(difyRequest.getRetrievalModel().getRerankingModel().getRerankingProviderName()).isEmpty();
    }

    @Test
    void uploadDocumentMapsOptionalCustomProcessingRules() {
        UUID userId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-1");
        dataset.setVisibility("PRIVATE");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);

        Document difyDocument = new Document();
        difyDocument.setId("doc-1");
        DocumentCreationResponse response = new DocumentCreationResponse();
        response.setDocument(difyDocument);
        response.setBatch("batch-1");
        when(documentClient.createDocumentByFileBlocking(eq("kb-key"), eq("dataset-1"), any(), any())).thenReturn(response);

        StudentDocumentUploadOptions options = new StudentDocumentUploadOptions();
        options.setIndexingTechnique("economy");
        ((com.fasterxml.jackson.databind.node.ObjectNode) storedConfiguration.path("document")).put("indexing_technique", "economy");
        options.setDocForm("text_model");
        options.setDocLanguage("English");
        options.setProcessRuleMode("custom");
        options.setRemoveExtraSpaces(true);
        options.setRemoveUrlsEmails(true);
        options.setRemoveStopwords(false);
        options.setSeparator("###");
        options.setMaxTokens(800);
        options.setChunkOverlap(80);

        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.md", "text/markdown", "content".getBytes(StandardCharsets.UTF_8));

        service.uploadDocument(userId, "dataset-1", file, options);

        ArgumentCaptor<com.fasterxml.jackson.databind.JsonNode> requestCaptor = ArgumentCaptor.forClass(com.fasterxml.jackson.databind.JsonNode.class);
        verify(sync).enqueue(eq("document"), any(), eq("dataset-1"), requestCaptor.capture());
        org.mockito.Mockito.verifyNoInteractions(documentClient);
        CreateDocumentByFileRequest request = json.convertValue(requestCaptor.getValue().path("configuration"), CreateDocumentByFileRequest.class);
        assertThat(request.getIndexingTechnique()).isEqualTo("economy");
        assertThat(request.getDocLanguage()).isEqualTo("English");
        assertThat(request.getProcessRule().getMode()).isEqualTo("custom");
        ProcessRule.ProcessRuleRules rules = request.getProcessRule().getRules();
        assertThat(rules.getSegmentation().getSeparator()).isEqualTo("###");
        assertThat(rules.getSegmentation().getMaxTokens()).isEqualTo(800);
        assertThat(rules.getSegmentation().getChunkOverlap()).isEqualTo(80);
        assertThat(rules.getPreProcessingRules())
                .extracting(ProcessRule.PreprocessingRule::getId, ProcessRule.PreprocessingRule::getEnabled)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("remove_extra_spaces", true),
                        org.assertj.core.groups.Tuple.tuple("remove_urls_emails", true),
                        org.assertj.core.groups.Tuple.tuple("remove_stopwords", false));
    }

    @Test
    void uploadDocumentRejectsChunkOverlapNotSmallerThanMaxTokens() {
        UUID userId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-1");
        dataset.setVisibility("PRIVATE");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);

        StudentDocumentUploadOptions options = new StudentDocumentUploadOptions();
        options.setProcessRuleMode("custom");
        options.setSeparator("\\n");
        options.setMaxTokens(200);
        options.setChunkOverlap(200);

        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "content".getBytes(StandardCharsets.UTF_8));

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.uploadDocument(userId, "dataset-1", file, options))
                .withMessageContaining("重叠长度");

        verify(documentClient, never()).createDocumentByFileBlocking(any(), any(), any(), any());
    }
}
