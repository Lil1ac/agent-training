package com.agent.training.resource.model;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.nativeflow.DirectModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import org.junit.jupiter.api.Test;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkflowModelCatalogTest {
    private final DirectModelClient client = mock(DirectModelClient.class);
    private final WorkflowModelCatalog catalog = new WorkflowModelCatalog(client);

    @Test
    void exposesOnlyTheConfiguredModelForTheRequestedType() {
        var model = new PlatformModelBinding(UUID.randomUUID(), "llm", "platform", "test-chat", 3L);
        when(client.binding("llm")).thenReturn(model);
        var page = catalog.get("llm");
        assertThat(page.models()).containsExactly(page.defaultModel());
        assertThat(page.defaultModel().id()).isEqualTo(model.id().toString());
        assertThat(catalog.get("rerank").models()).isEmpty();
        assertThat(catalog.get("text-embedding").defaultModel()).isNull();
        assertThatThrownBy(() -> catalog.get("unknown")).isInstanceOf(BusinessException.class);
    }
}
