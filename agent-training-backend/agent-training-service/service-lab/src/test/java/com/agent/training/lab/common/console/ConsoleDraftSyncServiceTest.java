package com.agent.training.lab.common.console;

import com.dify.infra.console.client.DifyWorkflowClient;
import com.dify.infra.console.converter.DifyWorkflowConverter;
import com.dify.infra.console.model.DifyWorkflowDraft;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConsoleDraftSyncServiceTest {

    @Mock
    private DifyWorkflowClient difyWorkflowClient;

    @Mock
    private DifyWorkflowConverter difyWorkflowConverter;

    @Test
    void syncDraftSkipsDifyCallWhenSameGraphWasAlreadySynced() {
        ConsoleDraftSyncService service = new ConsoleDraftSyncService(difyWorkflowClient, difyWorkflowConverter);
        Map<String, Object> graph = Map.of("nodes", List.of(), "edges", List.of());
        Map<String, Object> dsl = Map.of("graph", graph);
        DifyWorkflowDraft remoteDraft = new DifyWorkflowDraft();
        remoteDraft.setHash("remote-hash");

        when(difyWorkflowClient.getWorkflowDraft("app-1")).thenReturn(remoteDraft);
        when(difyWorkflowConverter.convertToDifyDSL(graph)).thenReturn(dsl);

        service.syncDraft("app-1", graph, "workflow");
        service.syncDraft("app-1", graph, "workflow");

        verify(difyWorkflowClient, times(1)).getWorkflowDraft("app-1");
        verify(difyWorkflowClient, times(1)).syncWorkflowDraft(eq("app-1"), any(DifyWorkflowDraft.class));
    }

    @Test
    void syncDraftDoesNotReuseCacheAcrossModes() {
        ConsoleDraftSyncService service = new ConsoleDraftSyncService(difyWorkflowClient, difyWorkflowConverter);
        Map<String, Object> graph = Map.of("nodes", List.of(), "edges", List.of());
        Map<String, Object> dsl = Map.of("graph", graph);

        when(difyWorkflowConverter.convertToDifyDSL(graph)).thenReturn(dsl);

        service.syncDraft("app-1", graph, "workflow");
        service.syncDraft("app-1", graph, "advanced-chat");

        ArgumentCaptor<DifyWorkflowDraft> draftCaptor = ArgumentCaptor.forClass(DifyWorkflowDraft.class);
        verify(difyWorkflowClient, times(2)).syncWorkflowDraft(eq("app-1"), draftCaptor.capture());
        assertThat(draftCaptor.getAllValues().get(0).getConversationVariables()).isEmpty();
        assertThat(draftCaptor.getAllValues().get(1).getFeatures()).containsKey("text_to_speech");
    }

    @Test
    void syncDraftDoesNotCacheFailedSync() {
        ConsoleDraftSyncService service = new ConsoleDraftSyncService(difyWorkflowClient, difyWorkflowConverter);
        Map<String, Object> graph = Map.of("nodes", List.of(), "edges", List.of());
        Map<String, Object> dsl = Map.of("graph", graph);

        when(difyWorkflowConverter.convertToDifyDSL(graph)).thenReturn(dsl);
        when(difyWorkflowClient.syncWorkflowDraft(eq("app-1"), any(DifyWorkflowDraft.class)))
                .thenThrow(new IllegalStateException("sync failed"))
                .thenReturn(new com.dify.infra.console.response.DifyWorkflowSyncResponse());

        try {
            service.syncDraft("app-1", graph, "workflow");
        } catch (IllegalStateException ignored) {
            // expected for the first attempt
        }
        service.syncDraft("app-1", graph, "workflow");

        verify(difyWorkflowClient, times(2)).syncWorkflowDraft(eq("app-1"), any(DifyWorkflowDraft.class));
        verify(difyWorkflowClient, never()).syncWorkflowDraft(eq("app-2"), any(DifyWorkflowDraft.class));
    }
}
