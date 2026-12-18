package com.agent.training.resource.archive;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.resource.service.StudentKnowledgeDatasetService;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class KnowledgeArchiveControllerTest {
    @Test
    void rawDownloadRequiresTheCurrentUsersDatasetAccess() {
        var archive = mock(KnowledgeDocumentArchive.class);
        var datasets = mock(StudentKnowledgeDatasetService.class);
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        var controller = new KnowledgeArchiveController(archive, datasets, jwt);
        var owner = UUID.randomUUID();
        var stranger = UUID.randomUUID();
        var datasetId = UUID.randomUUID().toString();
        var documentId = UUID.randomUUID().toString();
        doThrow(new BusinessException(403, "forbidden")).when(datasets).assertReadable(stranger, datasetId);

        String otherTeacher = "Bearer " + jwt.generateAccessToken(stranger, "teacher", "teacher");
        assertThat(controller.original(otherTeacher, datasetId, documentId).getStatusCode().value()).isEqualTo(403);
        assertThat(controller.original(null, datasetId, documentId).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(archive);

        byte[] contents = "original".getBytes(StandardCharsets.UTF_8);
        when(archive.original(datasetId, documentId)).thenReturn(
                Optional.of(new KnowledgeDocumentArchive.Original("测试.txt", contents)));
        String student = "Bearer " + jwt.generateAccessToken(owner, "student", "student");
        var download = controller.original(student, datasetId, documentId);
        assertThat(download.getStatusCode().value()).isEqualTo(200);
        assertThat(download.getBody().getByteArray()).isEqualTo(contents);
        assertThat(download.getHeaders().getContentDisposition().getFilename()).isEqualTo("测试.txt");
    }
}
