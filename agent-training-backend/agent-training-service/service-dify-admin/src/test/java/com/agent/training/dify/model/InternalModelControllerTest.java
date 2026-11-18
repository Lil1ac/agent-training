package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class InternalModelControllerTest {
    @Test void dedicatedLlmBindingCarriesOnlySynchronizedProviderRevision() {
        var store = mock(PlatformModelStore.class);
        var controller = new InternalModelController(store, mock(WorkflowModelCatalog.class));
        UUID id = UUID.randomUUID();
        when(store.availableLlm(id)).thenReturn(new PlatformModelStore.LlmSelection(id, "unit/provider", "judge", 3L),
                new PlatformModelStore.LlmSelection(id, "unit/provider", "judge", null));

        assertThat(controller.resolveLlm(id).revision()).isEqualTo(3L);
        assertThat(controller.resolveLlm(id).revision()).isNull();
    }
    @Test void resolvesOnlyAvailableModelOfRequestedTypeWithoutCredentials() {
        var store = mock(PlatformModelStore.class); var json = new ObjectMapper(); var id = UUID.randomUUID();
        when(store.models("text-embedding")).thenReturn(List.of(new PlatformModelStore.StoredModel(id, "unit/provider",
                json.createObjectNode(), json.createObjectNode().put("model", "embedding"), true, true)));
        var controller = new InternalModelController(store, mock(WorkflowModelCatalog.class));
        assertThat(controller.resolve("text-embedding", id).model()).isEqualTo("embedding");
        assertThatThrownBy(() -> controller.resolve("rerank", id)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> controller.resolve("text-embedding", UUID.randomUUID())).isInstanceOf(BusinessException.class);
    }
    @Test void rejectsUnavailableAndUnsupportedModels() {
        var store = mock(PlatformModelStore.class); var json = new ObjectMapper(); var id = UUID.randomUUID();
        when(store.models("text-embedding")).thenReturn(List.of(new PlatformModelStore.StoredModel(id, "unit/provider",
                json.createObjectNode(), json.createObjectNode().put("model", "embedding"), true, false)));
        var controller = new InternalModelController(store, mock(WorkflowModelCatalog.class));
        assertThatThrownBy(() -> controller.resolve("text-embedding", id)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> controller.resolve("llm", id)).isInstanceOf(BusinessException.class);
    }

    @Test void selectsAnAvailableDefaultOrTheOnlyAvailableChatModel() {
        var catalog = mock(WorkflowModelCatalog.class);
        var controller = new InternalModelController(mock(PlatformModelStore.class), catalog);
        var first = new WorkflowModelCatalog.Model("unit/first", "供应商", "first", "模型一", "chat", UUID.randomUUID().toString());
        var preferred = new WorkflowModelCatalog.Model("unit/second", "供应商", "preferred", "模型二", "chat", UUID.randomUUID().toString());
        when(catalog.get("llm")).thenReturn(
                new WorkflowModelCatalog.Catalog(List.of(first, preferred), preferred,
                        new WorkflowModelCatalog.Selection(preferred.provider(), preferred.model())),
                new WorkflowModelCatalog.Catalog(List.of(first), null, null),
                new WorkflowModelCatalog.Catalog(List.of(first, preferred), null, null),
                new WorkflowModelCatalog.Catalog(List.of(first), null,
                        new WorkflowModelCatalog.Selection(preferred.provider(), preferred.model())));

        assertThat(controller.defaultLlm().model()).isEqualTo("preferred");
        assertThat(controller.defaultLlm().model()).isEqualTo("first");
        assertThat(controller.defaultLlm()).isNull();
        assertThat(controller.defaultLlm()).isNull();
    }
}
