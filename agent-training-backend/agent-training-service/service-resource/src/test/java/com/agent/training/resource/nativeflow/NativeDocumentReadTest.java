package com.agent.training.resource.nativeflow;

import com.agent.training.resource.knowledge.KnowledgeGradingCorpus;
import com.agent.training.resource.service.StudentKnowledgeDatasetService;
import com.agent.training.workflow.client.NodeRuntimeClient.Document;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NativeDocumentReadTest {
    private final StudentKnowledgeDatasetService datasets = mock(StudentKnowledgeDatasetService.class);
    private final KnowledgeGradingCorpus corpus = mock(KnowledgeGradingCorpus.class);
    private final NativeIndexStore index = mock(NativeIndexStore.class);
    private final NativeSearch search = new NativeSearch(datasets, corpus, index, mock(DirectModelClient.class));
    private final UUID actor = UUID.randomUUID();
    private final UUID dataset = UUID.randomUUID();
    private final UUID doc = UUID.randomUUID();
    private final Document request = new Document(actor, dataset, doc, "v1");

    @Test
    void readsOnlyCurrentDocumentAndChecksBothSidesOfRead() {
        when(corpus.documentRevision(dataset, doc, actor)).thenReturn("v1", "v1", "v1", "v2");
        when(index.document(dataset, doc)).thenReturn(List.of("第一段\n", "第二段{{#s.q#}}"));
        assertEquals("第一段\n第二段{{#s.q#}}", search.document(request));
        assertThrows(IllegalArgumentException.class, () -> search.document(request));
        verify(datasets, times(4)).assertReadableBatch(actor, List.of(dataset.toString()));
        assertThrows(IllegalArgumentException.class, () -> search.document(request));
        verify(index, times(2)).document(dataset, doc);
    }

    @Test
    void rejectsPartialMismatchedAndOversizedDocuments() {
        when(corpus.documentRevision(dataset, doc, actor)).thenReturn("v1");
        when(index.document(dataset, doc)).thenReturn(java.util.Arrays.asList("part", null))
                .thenReturn(List.of()).thenReturn(List.of("x".repeat(64000), "x"))
                .thenReturn(java.util.Collections.nCopies(257, "x"));
        for (int i = 0; i < 4; i++) assertThrows(IllegalArgumentException.class, () -> search.document(request));
        when(index.document(dataset, doc)).thenReturn(List.of("x".repeat(64000)));
        assertEquals(64000, search.document(request).length());
    }
}
