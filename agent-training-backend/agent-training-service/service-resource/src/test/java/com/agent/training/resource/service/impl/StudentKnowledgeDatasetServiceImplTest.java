package com.agent.training.resource.service.impl;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.constant.RoleConstants;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.archive.KnowledgeDocumentArchive;
import com.agent.training.resource.dto.CreateStudentDatasetRequest;
import com.agent.training.resource.entity.StudentDataset;
import com.agent.training.resource.entity.StudentDatasetDocument;
import com.agent.training.resource.mapper.StudentDatasetDocumentMapper;
import com.agent.training.resource.mapper.StudentDatasetMapper;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;

class StudentKnowledgeDatasetServiceImplTest {

    private StudentDatasetMapper datasetMapper;
    private StudentDatasetDocumentMapper documentMapper;
    private KnowledgeDocumentArchive archive;
    private StudentKnowledgeDatasetServiceImpl service;
    private com.agent.training.resource.knowledge.KnowledgeSyncStore sync;
    private com.agent.training.resource.knowledge.KnowledgeConfigurationStore configurations;
    private com.fasterxml.jackson.databind.node.ObjectNode storedConfiguration;
    private com.agent.training.model.client.PlatformModelClient models;
    private final com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();

    @BeforeEach
    void setUp() {
        datasetMapper = mock(StudentDatasetMapper.class);
        documentMapper = mock(StudentDatasetDocumentMapper.class);
        archive = mock(KnowledgeDocumentArchive.class);
        sync = mock(com.agent.training.resource.knowledge.KnowledgeSyncStore.class);
        configurations = mock(com.agent.training.resource.knowledge.KnowledgeConfigurationStore.class);
        models = mock(com.agent.training.model.client.PlatformModelClient.class);
        when(models.resolve(eq("text-embedding"), any())).thenAnswer(inv -> new com.agent.training.model.dto.PlatformModelBinding(inv.getArgument(1), "text-embedding", "unit/provider", "unit-embedding"));
        storedConfiguration = json.createObjectNode();
        storedConfiguration.put("indexingTechnique", "economy");
        when(configurations.get(any())).thenAnswer(inv -> new com.agent.training.resource.knowledge.KnowledgeConfigurationStore.Configuration(inv.getArgument(0), storedConfiguration, 1, false));
        service = new StudentKnowledgeDatasetServiceImpl(datasetMapper, documentMapper, archive, sync, json, configurations, models, mock(com.agent.training.resource.knowledge.KnowledgeContentStore.class),
                new com.agent.training.resource.nativeflow.NativeDocumentReader("", ""));
    }

    private com.agent.training.resource.dto.KnowledgeDatasetSettings settings() {
        var result = new com.agent.training.resource.dto.KnowledgeDatasetSettings();
        result.setEmbeddingModelId(UUID.randomUUID());
        return result;
    }

    @Test
    void createDatasetRecordsStudentOwnership() {
        UUID userId = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();

        CreateStudentDatasetRequest request = new CreateStudentDatasetRequest();
        request.setSettings(settings()); request.setName("课程笔记");
        request.setDescription("我的课程资料");
        request.setSourceTaskId(taskId);

        StudentDataset created = service.createDataset(userId, request);

        assertThat(created.getDatasetId()).isEqualTo(created.getId().toString());
        verify(sync).enqueue(eq("dataset"), eq(created.getDatasetId()), eq(created.getDatasetId()), any());
        assertThat(created.getUserId()).isEqualTo(userId);
        assertThat(created.getSourceTaskId()).isEqualTo(taskId);
        assertThat(created.getVisibility()).isEqualTo("PRIVATE");

        ArgumentCaptor<StudentDataset> captor = ArgumentCaptor.forClass(StudentDataset.class);
        verify(datasetMapper).insert(captor.capture());
        assertThat(captor.getValue().getId()).isNotNull();
        assertThat(captor.getValue().getDatasetName()).isEqualTo("课程笔记");
    }

    @Test
    void createDatasetRejectsNamesBeyondLengthLimit() {
        var request = new CreateStudentDatasetRequest();
        request.setSettings(settings()); request.setName("名".repeat(41));
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.createDataset(UUID.randomUUID(), request))
                .withMessageContaining("40");
        org.mockito.Mockito.verifyNoInteractions(sync, datasetMapper);
    }

    @Test
    void displayNameAtLengthLimitIsSaved() {
        var request = new CreateStudentDatasetRequest();
        request.setSettings(settings()); request.setName("名".repeat(40));
        var created = service.createDataset(UUID.randomUUID(), request);
        assertThat(created.getDatasetName()).isEqualTo(request.getName());
        assertThat(created.getSyncStatus()).isEqualTo("PENDING");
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
    }

    @Test
    void differentOwnersCanUseSameDisplayName() {
        var request = new CreateStudentDatasetRequest(); request.setSettings(settings()); request.setName("课程资料");
        var first = service.createDataset(UUID.randomUUID(), request);
        var second = service.createDataset(UUID.randomUUID(), request);
        assertThat(first.getDatasetId()).isNotEqualTo(second.getDatasetId());
        assertThat(first.getDatasetName()).isEqualTo(second.getDatasetName());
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
                .withMessageContaining("同名知识库");
        verify(sync, never()).enqueue(any(), any(), any(), any());
    }

    @Test
    void uploadDocumentRejectsDatasetNotOwnedByUser() {
        UUID userId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "content".getBytes(StandardCharsets.UTF_8));
        when(datasetMapper.selectOne(any())).thenReturn(null);

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.uploadDocument(userId, "dataset-other", file))
                .withMessageContaining("无权");

        verify(sync, never()).enqueue(any(), any(), any(), any());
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
        verify(sync).attachDocumentStatus("dataset-1", records);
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
        verify(documentMapper).deleteById(localDocumentId);
    }

    @Test
    void uploadDocumentSavesOriginalAndQueuesIndex() {
        UUID userId = UUID.randomUUID();
        StudentDataset dataset = new StudentDataset();
        dataset.setUserId(userId);
        dataset.setDatasetId("dataset-1");
        dataset.setVisibility("PRIVATE");
        when(datasetMapper.selectOne(any())).thenReturn(dataset);


        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "content".getBytes(StandardCharsets.UTF_8));

        StudentDatasetDocument created = service.uploadDocument(userId, "dataset-1", file);

        assertThat(created.getDocumentId()).isEqualTo(created.getId().toString());
        assertThat(created.getSyncStatus()).isEqualTo("PENDING");
        ArgumentCaptor<StudentDatasetDocument> captor = ArgumentCaptor.forClass(StudentDatasetDocument.class);
        verify(documentMapper).insert(captor.capture());
        assertThat(captor.getValue().getId()).isNotNull();
        verify(archive).saveOriginal("dataset-1", created.getDocumentId(), "notes.txt", "text/plain",
                "content".getBytes(StandardCharsets.UTF_8));

        ArgumentCaptor<com.fasterxml.jackson.databind.JsonNode> requestCaptor = ArgumentCaptor.forClass(com.fasterxml.jackson.databind.JsonNode.class);
        verify(sync).enqueue(eq("document"), any(), eq("dataset-1"), requestCaptor.capture());
        assertThat(requestCaptor.getValue().path("configuration")).isEqualTo(storedConfiguration);
    }

    @Test
    void vectorIndexRequiresAModelAndRejectsUnknownTechniques() {
        var request = new CreateStudentDatasetRequest();
        request.setName("测试资料");
        var settings = new com.agent.training.resource.dto.KnowledgeDatasetSettings();
        request.setSettings(settings);
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.createDataset(UUID.randomUUID(), request)).withMessageContaining("向量模型");
        settings.setIndexingTechnique("invalid");
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.createDataset(UUID.randomUUID(), request)).withMessageContaining("索引");
        verifyNoInteractions(sync);
    }
}
