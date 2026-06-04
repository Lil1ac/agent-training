package com.agent.training.dify.service.impl;

import com.agent.training.common.exception.BusinessException;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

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
    private StudentKnowledgeDatasetServiceImpl service;

    @BeforeEach
    void setUp() {
        datasetMapper = mock(StudentDatasetMapper.class);
        documentMapper = mock(StudentDatasetDocumentMapper.class);
        datasetClient = mock(DifyAppDatasetClient.class);
        documentClient = mock(DifyAppDocumentClient.class);
        service = new StudentKnowledgeDatasetServiceImpl(datasetMapper, documentMapper, datasetClient, documentClient);
        ReflectionTestUtils.setField(service, "knowledgeApiKey", "kb-key");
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
        request.setName("课程笔记");
        request.setDescription("我的课程资料");
        request.setSourceTaskId(taskId);

        StudentDataset created = service.createDataset(userId, request);

        assertThat(created.getDatasetId()).isEqualTo("dataset-1");
        assertThat(created.getUserId()).isEqualTo(userId);
        assertThat(created.getSourceTaskId()).isEqualTo(taskId);
        assertThat(created.getVisibility()).isEqualTo("PRIVATE");

        ArgumentCaptor<StudentDataset> captor = ArgumentCaptor.forClass(StudentDataset.class);
        verify(datasetMapper).insert(captor.capture());
        assertThat(captor.getValue().getId()).isNotNull();
        assertThat(captor.getValue().getDatasetName()).isEqualTo("课程笔记");
    }

    @Test
    void createDatasetRetriesWithUniqueDifyNameWhenWorkspaceNameDuplicates() {
        UUID userId = UUID.randomUUID();
        Dataset difyDataset = new Dataset();
        difyDataset.setId("dataset-1");
        difyDataset.setName("课程笔记-auto-suffix");
        difyDataset.setDescription("我的课程资料");
        when(datasetClient.createDatasetBlocking(eq("kb-key"), any()))
                .thenThrow(new DifyAppApiException(
                        409,
                        "/datasets",
                        "Dify service-api 调用失败: HTTP 409",
                        "{\"code\":\"dataset_name_duplicate\",\"message\":\"The dataset name already exists.\"}"))
                .thenReturn(difyDataset);

        CreateStudentDatasetRequest request = new CreateStudentDatasetRequest();
        request.setName("课程笔记");
        request.setDescription("我的课程资料");

        StudentDataset created = service.createDataset(userId, request);

        assertThat(created.getDatasetName()).isEqualTo("课程笔记");
        ArgumentCaptor<CreateDatasetRequest> difyRequestCaptor = ArgumentCaptor.forClass(CreateDatasetRequest.class);
        verify(datasetClient, org.mockito.Mockito.times(2)).createDatasetBlocking(eq("kb-key"), difyRequestCaptor.capture());
        assertThat(difyRequestCaptor.getAllValues().get(0).getName()).isEqualTo("课程笔记");
        assertThat(difyRequestCaptor.getAllValues().get(0).getRetrievalModel()).isNotNull();
        assertThat(difyRequestCaptor.getAllValues().get(0).getRetrievalModel().getRerankingModel()).isNotNull();
        assertThat(difyRequestCaptor.getAllValues().get(1).getName())
                .startsWith("课程笔记-" + userId.toString().substring(0, 8) + "-");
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
        request.setName("课程笔记");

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

        IndexingStatusResponse actual = service.getIndexingStatus(userId, "dataset-1", "batch-1");

        assertThat(actual.getData()).hasSize(1);
        verify(documentMapper).updateById(any(StudentDatasetDocument.class));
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
    void deleteDatasetDeletesDifyDatasetAndLocalRecords() {
        UUID userId = UUID.randomUUID();
        UUID localDatasetId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setId(localDatasetId);
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-1");
        dataset.setVisibility("PRIVATE");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);

        service.deleteDataset(userId, "dataset-1");

        verify(datasetClient).deleteDatasetBlocking("kb-key", "dataset-1");
        verify(documentMapper).delete(any());
        verify(datasetMapper).deleteById(localDatasetId);
    }

    @Test
    void deleteDatasetRejectsDatasetNotOwnedByUser() {
        UUID userId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-shared");
        dataset.setVisibility("TEACHER_SHARED");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.deleteDataset(userId, "dataset-shared"))
                .withMessageContaining("无权");

        verify(datasetClient, never()).deleteDatasetBlocking(any(), any());
    }

    @Test
    void deleteDocumentDeletesDifyDocumentAndLocalRecord() {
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

        verify(documentClient).deleteDocumentBlocking("kb-key", "dataset-1", "doc-1");
        verify(documentMapper).deleteById(localDocumentId);
    }

    @Test
    void uploadDocumentRecordsDifyDocumentAndBatch() {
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

        assertThat(created.getDocumentId()).isEqualTo("doc-1");
        assertThat(created.getBatch()).isEqualTo("batch-1");
        assertThat(created.getIndexingStatus()).isEqualTo("waiting");
        ArgumentCaptor<StudentDatasetDocument> captor = ArgumentCaptor.forClass(StudentDatasetDocument.class);
        verify(documentMapper).insert(captor.capture());
        assertThat(captor.getValue().getId()).isNotNull();

        ArgumentCaptor<CreateDocumentByFileRequest> requestCaptor = ArgumentCaptor.forClass(CreateDocumentByFileRequest.class);
        verify(documentClient, times(1)).createDocumentByFileBlocking(eq("kb-key"), eq("dataset-1"), any(), requestCaptor.capture());
        CreateDocumentByFileRequest difyRequest = requestCaptor.getValue();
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

        DocumentCreationResponse response = new DocumentCreationResponse();
        response.setBatch("batch-1");
        when(documentClient.createDocumentByFileBlocking(eq("kb-key"), eq("dataset-1"), any(), any())).thenReturn(response);

        StudentDocumentUploadOptions options = new StudentDocumentUploadOptions();
        options.setIndexingTechnique("economy");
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

        ArgumentCaptor<CreateDocumentByFileRequest> requestCaptor = ArgumentCaptor.forClass(CreateDocumentByFileRequest.class);
        verify(documentClient).createDocumentByFileBlocking(eq("kb-key"), eq("dataset-1"), any(), requestCaptor.capture());
        CreateDocumentByFileRequest request = requestCaptor.getValue();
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
