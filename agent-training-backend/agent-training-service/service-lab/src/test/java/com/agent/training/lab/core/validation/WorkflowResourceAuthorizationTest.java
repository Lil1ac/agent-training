package com.agent.training.lab.core.validation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.resource.dto.KnowledgeAccessRequest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class WorkflowResourceAuthorizationTest {
    @Test
    void nestedGraphResourceReferencesAreAuthorizedTogetherAndDeduplicated() {
        var client = mock(KnowledgeAccessClient.class);
        when(client.authorize(any())).thenReturn(com.agent.training.common.model.ApiResponse.success(true));
        var authorization = new WorkflowResourceAuthorization(client);
        UUID user = UUID.randomUUID();
        String own = UUID.randomUUID().toString();
        String shared = UUID.randomUUID().toString();
        authorization.authorize(user, Map.of("graph", Map.of("nodes", List.of(
                Map.of("data", Map.of("dataset_id", own)),
                Map.of("data", Map.of("dataset_id", shared)),
                Map.of("data", Map.of("dataset_id", own))))));
        verify(client).authorize(new KnowledgeAccessRequest(user, List.of(own, shared)));
        verifyNoMoreInteractions(client);
    }

    @Test
    void rejectedOrDynamicKnowledgeReferencesCannotBeExecuted() {
        var client = mock(KnowledgeAccessClient.class);
        var authorization = new WorkflowResourceAuthorization(client);
        doThrow(new BusinessException(403, "无权访问指定的知识库")).when(client).authorize(any());
        assertThatThrownBy(() -> authorization.authorize(UUID.randomUUID(),
                Map.of("dataset_id", UUID.randomUUID().toString()))).isInstanceOf(BusinessException.class);
        reset(client);
        assertThatThrownBy(() -> authorization.authorize(UUID.randomUUID(),
                Map.of("dataset_id", "{{#inputs.dataset#}}"))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> authorization.authorize(UUID.randomUUID(),
                Map.of("dataset_id", List.of(UUID.randomUUID().toString())))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(client);
    }
}
