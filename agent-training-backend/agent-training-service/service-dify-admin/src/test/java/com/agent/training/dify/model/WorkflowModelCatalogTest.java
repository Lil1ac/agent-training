package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.mapper.WorkflowModelDefaultMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkflowModelCatalogTest {
    @Test
    void readsLocalModelsAndPreservesUnavailableDefaultWithoutRewritingIt() throws Exception {
        var store = mock(PlatformModelStore.class);
        var defaults = mock(WorkflowModelDefaultMapper.class);
        var json = new ObjectMapper();
        var previous = new WorkflowModelCatalog.Selection("removed", "old-model");
        var catalog = new WorkflowModelCatalog(store, defaults);
        when(defaults.get("rerank")).thenReturn(previous);
        when(store.models("rerank")).thenReturn(List.of(
                new PlatformModelStore.StoredModel(UUID.randomUUID(), "a", json.readTree("{}"),
                        json.readTree("{\"model\":\"shared\"}"), true, true),
                new PlatformModelStore.StoredModel(UUID.randomUUID(), "b", json.readTree("{}"),
                        json.readTree("{\"model\":\"shared\"}"), true, true),
                new PlatformModelStore.StoredModel(UUID.randomUUID(), "c", json.readTree("{}"),
                        json.readTree("{\"model\":\"pending\"}"), true, false)));
        var response = catalog.get("rerank");
        assertThat(response.models()).extracting(WorkflowModelCatalog.Model::provider).containsExactly("a", "b");
        assertThat(response.configuredDefault()).isEqualTo(previous);
        assertThat(response.defaultModel()).isNull();
        assertThatThrownBy(() -> catalog.setDefault("rerank", previous)).isInstanceOf(BusinessException.class);
        catalog.setDefault("rerank", new WorkflowModelCatalog.Selection("a", "shared"));
        verify(defaults).upsert("rerank", "a", "shared");
    }
}
