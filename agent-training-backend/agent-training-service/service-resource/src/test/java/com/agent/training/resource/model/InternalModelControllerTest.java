package com.agent.training.resource.model;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.model.dto.PlatformModelBinding;
import org.junit.jupiter.api.Test;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class InternalModelControllerTest {
    private final WorkflowModelCatalog catalog = mock(WorkflowModelCatalog.class);
    private final InternalModelController api = new InternalModelController(catalog);

    @Test
    void resolvesTheConfiguredChatOnlyWithMatchingIdentityAndVersion() {
        var model = new PlatformModelBinding(UUID.randomUUID(), "llm", "platform", "chat", 7L);
        when(catalog.binding("llm")).thenReturn(model);
        assertThat(api.defaultLlm()).isEqualTo(model);
        assertThat(api.resolveLlm(model.id())).isEqualTo(model);
        assertThat(api.resolveChat("platform", "chat")).isEqualTo(model);
        assertThat(api.resolveChat("other", "chat")).isNull();
        assertThat(api.resolveLlm(UUID.randomUUID())).isNull();
    }

    @Test
    void knowledgeBindingsRequireCorrectTypeAndId() {
        var model = new PlatformModelBinding(UUID.randomUUID(), "text-embedding", "platform", "embedding", 2L);
        when(catalog.binding(model.type())).thenReturn(model);
        assertThat(api.resolve(model.type(), model.id())).isEqualTo(model);
        for (var type : java.util.List.of("llm", "rerank", "unknown")) {
            assertThatThrownBy(() -> api.resolve(type, model.id())).isInstanceOf(BusinessException.class);
        }
        assertThatThrownBy(() -> api.resolve(model.type(), UUID.randomUUID())).isInstanceOf(BusinessException.class);
    }
}
