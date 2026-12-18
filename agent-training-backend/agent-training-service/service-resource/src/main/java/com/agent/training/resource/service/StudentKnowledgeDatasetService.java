package com.agent.training.resource.service;

import com.agent.training.resource.dto.CreateStudentDatasetRequest;
import com.agent.training.resource.dto.StudentDatasetVO;
import com.agent.training.resource.entity.StudentDataset;
import com.agent.training.resource.entity.StudentDatasetDocument;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface StudentKnowledgeDatasetService {

    List<String> uploadFormats();

    List<StudentDatasetVO> listAvailableDatasets(UUID userId, UUID taskId);

    StudentDataset createDataset(UUID userId, CreateStudentDatasetRequest request);

    StudentDatasetDocument uploadDocument(
            UUID userId,
            String datasetId,
                MultipartFile file);

    List<StudentDatasetDocument> listUploadRecords(UUID userId, String datasetId);

    void deleteDataset(UUID userId, String datasetId);

    void deleteDocument(UUID userId, String datasetId, String documentId);

    void assertReadable(UUID userId, String datasetId);

    void assertReadableBatch(UUID userId, java.util.List<String> datasetIds);

    void retryDataset(UUID userId, String datasetId);

    void retryDocument(UUID userId, String datasetId, String documentId);

    com.agent.training.resource.dto.KnowledgeSettingsView getSettings(UUID userId, String datasetId);

    void saveSettings(UUID userId, String datasetId, com.agent.training.resource.dto.KnowledgeDatasetSettings settings);

    void rebuildDataset(UUID userId, String datasetId);
}
