package com.agent.training.lab.core.validation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.client.KnowledgeAccessClient;
import com.agent.training.dify.dto.KnowledgeAccessRequest;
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
        authorization.authorize(user, Map.of("workflow", Map.of("graph", Map.of("nodes", List.of(
                Map.of("data", Map.of("dataset_ids", List.of(own, shared))),
                Map.of("data", Map.of("dataset_ids", List.of(own))))))));
        verify(client).authorize(new KnowledgeAccessRequest(user, List.of(own, shared)));
        verifyNoMoreInteractions(client);
    }

    @Test
    void rejectedOrDynamicKnowledgeReferencesCannotBeExecuted() {
        var client = mock(KnowledgeAccessClient.class);
        var authorization = new WorkflowResourceAuthorization(client);
        doThrow(new BusinessException(403, "无权访问指定的知识库")).when(client).authorize(any());
        assertThatThrownBy(() -> authorization.authorize(UUID.randomUUID(),
                Map.of("dataset_ids", List.of(UUID.randomUUID().toString())))).isInstanceOf(BusinessException.class);
        reset(client);
        assertThatThrownBy(() -> authorization.authorize(UUID.randomUUID(),
                Map.of("dataset_ids", List.of("{{#inputs.dataset#}}")))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(client);
    }
}
