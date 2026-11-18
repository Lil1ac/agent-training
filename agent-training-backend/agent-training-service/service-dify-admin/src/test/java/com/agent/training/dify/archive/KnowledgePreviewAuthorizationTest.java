package com.agent.training.dify.archive;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.dify.controller.KnowledgeBaseController;
import com.agent.training.dify.service.KnowledgeBaseService;
import com.agent.training.dify.service.StudentKnowledgeDatasetService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

class KnowledgePreviewAuthorizationTest {
    @Test
    void omittingUserIdDoesNotBypassKnowledgeOwnershipChecks() {
        var knowledge = mock(KnowledgeBaseService.class);
        var datasets = mock(StudentKnowledgeDatasetService.class);
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        var controller = new KnowledgeBaseController(knowledge, datasets, new ObjectMapper(), jwt);
        UUID student = UUID.randomUUID();
        String token = "Bearer " + jwt.generateAccessToken(student, "test", "student");
        doThrow(new BusinessException(403, "无权读取知识库")).when(datasets).assertReadable(student, "private");

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> controller.listDocuments(token, "private", null, null, 1, 20));
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> controller.listSegments(token, "private", "document", null, 1, 20));
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> controller.getDataset(token, "private"));
        verifyNoInteractions(knowledge);
    }

    @Test
    void omittedUserIdStillAllowsAuthorizedKnowledgePreview() {
        var knowledge = mock(KnowledgeBaseService.class);
        var datasets = mock(StudentKnowledgeDatasetService.class);
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        var controller = new KnowledgeBaseController(knowledge, datasets, new ObjectMapper(), jwt);
        UUID student = UUID.randomUUID();
        controller.listDocuments("Bearer " + jwt.generateAccessToken(student, "test", "student"),
                "shared", null, null, 1, 20);
        verify(datasets).assertReadable(student, "shared");
        verify(knowledge).listDocuments(eq("shared"), any());
    }

    @Test
    void doesNotFallbackToLegacyDifyResources() {
        var knowledge = mock(KnowledgeBaseService.class);
        var studentDatasets = mock(StudentKnowledgeDatasetService.class);
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        var controller = new KnowledgeBaseController(knowledge, studentDatasets, new ObjectMapper(), jwt);
        when(knowledge.listSegments(eq("dataset"), eq("document"), any())).thenThrow(
                new BusinessException("embedding_provider_unavailable", "provider unavailable"));

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> controller.listSegments(null, "dataset", "document", null, 1, 20));

        String admin = "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "test", "admin");
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> controller.listSegments(admin, "dataset", "document", null, 1, 20));
    }
}
