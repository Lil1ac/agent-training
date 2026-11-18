package com.agent.training.dify.service;

import com.agent.training.dify.dto.CreateStudentDatasetRequest;
import com.agent.training.dify.dto.StudentDocumentUploadOptions;
import com.agent.training.dify.dto.StudentDatasetVO;
import com.agent.training.dify.entity.StudentDataset;
import com.agent.training.dify.entity.StudentDatasetDocument;
import com.dify.infra.app.knowledge.document.dto.IndexingStatusResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface StudentKnowledgeDatasetService {

    List<StudentDatasetVO> listAvailableDatasets(UUID userId, UUID taskId);

    StudentDataset createDataset(UUID userId, CreateStudentDatasetRequest request);

    StudentDatasetDocument uploadDocument(
            UUID userId,
            String datasetId,
            MultipartFile file,
            StudentDocumentUploadOptions options);

    List<StudentDatasetDocument> listUploadRecords(UUID userId, String datasetId);

    void deleteDataset(UUID userId, String datasetId);

    void deleteDocument(UUID userId, String datasetId, String documentId);

    IndexingStatusResponse getIndexingStatus(UUID userId, String datasetId, String batch);

    void assertReadable(UUID userId, String datasetId);

    void assertReadableBatch(UUID userId, java.util.List<String> datasetIds);

    void retryDataset(UUID userId, String datasetId);

    void retryDocument(UUID userId, String datasetId, String documentId);

    com.agent.training.dify.dto.KnowledgeSettingsView getSettings(UUID userId, String datasetId);

    void saveSettings(UUID userId, String datasetId, com.agent.training.dify.dto.KnowledgeDatasetSettings settings);

    void rebuildDataset(UUID userId, String datasetId);
}
