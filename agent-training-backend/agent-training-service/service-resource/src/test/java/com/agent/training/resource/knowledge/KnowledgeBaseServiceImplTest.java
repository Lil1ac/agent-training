package com.agent.training.resource.knowledge;

import com.agent.training.common.model.PageResult;
import com.agent.training.resource.service.KnowledgeBaseService.Query;
import com.fasterxml.jackson.databind.JsonNode;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.mapper.StudentDatasetDocumentMapper;
import com.agent.training.resource.mapper.StudentDatasetMapper;
import com.agent.training.resource.service.impl.KnowledgeBaseServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class KnowledgeBaseServiceImplTest {
    private final KnowledgeSyncStore store = mock(KnowledgeSyncStore.class);
    private final KnowledgeContentStore contents = mock(KnowledgeContentStore.class);
    private final KnowledgeBaseServiceImpl service = new KnowledgeBaseServiceImpl(
            store, mock(StudentDatasetDocumentMapper.class), mock(KnowledgeDocumentViewMapper.class),
            mock(StudentDatasetMapper.class), contents);

    private void document(String status) {
        when(store.find("document", "document")).thenReturn(new KnowledgeSyncStore.Job(
                UUID.randomUUID(), "document", "document", "dataset", null, 1, false, status, null, null));
    }

    @Test
    void omittedPaginationUsesDefaultsForManagedPreview() {
        document("READY");
        var result = new PageResult<JsonNode>();
        when(contents.preview("dataset", "document", 1, 20)).thenReturn(result);
        assertThat(service.listSegments("dataset", "document", new Query(null, null, null))).isSameAs(result);
        verify(contents).preview("dataset", "document", 1, 20);
    }

    @Test
    void pendingDocumentPreviewReportsLocalIndexState() {
        document("INDEXING");
        var empty = new PageResult<JsonNode>(); empty.setTotal(0);
        when(contents.preview("dataset", "document", 1, 20)).thenReturn(empty);
        assertThat(service.listSegments("dataset", "document", new Query(null, null, null)).getTotal()).isZero();
        verify(contents).preview("dataset", "document", 1, 20);
    }

    @Test
    void previewClampsPageAndPageSizeBeforeCallingTheStore() {
        document("READY");
        service.listSegments("dataset", "document", new Query(null, -2, 5000));
        verify(contents).preview("dataset", "document", 1, 100);
    }

    @Test
    void documentFromAnotherDatasetCannotBePreviewed() {
        document("READY");
        assertThatThrownBy(() -> service.listSegments("other", "document", new Query(null, null, null)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(contents);
    }
}
