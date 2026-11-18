package com.agent.training.dify.knowledge;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.mapper.StudentDatasetDocumentMapper;
import com.agent.training.dify.mapper.StudentDatasetMapper;
import com.agent.training.dify.service.impl.KnowledgeBaseServiceImpl;
import com.dify.infra.app.knowledge.dataset.client.DifyAppDatasetClient;
import com.dify.infra.app.knowledge.document.client.DifyAppDocumentClient;
import com.dify.infra.app.knowledge.segment.client.DifyAppSegmentClient;
import com.dify.infra.app.knowledge.segment.dto.SegmentListQuery;
import com.dify.infra.app.knowledge.segment.dto.SegmentListResponse;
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
                UUID.randomUUID(), "document", "document", "dataset", null, "copy", 1, false, status, null, null));
    }

    @Test
    void omittedPaginationUsesDefaultsForManagedPreview() {
        document("READY");
        var result = new SegmentListResponse();
        when(contents.preview("dataset", "document", 1, 20)).thenReturn(result);
        assertThat(service.listSegments("dataset", "document", new SegmentListQuery())).isSameAs(result);
        verify(contents).preview("dataset", "document", 1, 20);
    }

    @Test
    void pendingDocumentPreviewDoesNotCallDify() {
        document("INDEXING");
        var empty = new SegmentListResponse(); empty.setTotal(0);
        when(contents.preview("dataset", "document", 1, 20)).thenReturn(empty);
        assertThat(service.listSegments("dataset", "document", new SegmentListQuery()).getTotal()).isZero();
        verify(contents).preview("dataset", "document", 1, 20);
    }

    @Test
    void documentFromAnotherDatasetCannotBePreviewed() {
        document("READY");
        assertThatThrownBy(() -> service.listSegments("other", "document", new SegmentListQuery()))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(contents);
    }
}
