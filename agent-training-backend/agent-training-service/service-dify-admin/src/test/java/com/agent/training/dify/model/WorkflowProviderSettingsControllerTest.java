package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkflowProviderSettingsControllerTest {
    @Test
    void requiresAnAdminForEveryCredentialAndDiscoveryOperation() throws Exception {
        var registry = mock(PlatformModelRegistry.class);
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        var controller = new WorkflowProviderSettingsController(registry, jwt);
        var provider = UUID.randomUUID();
        var credential = UUID.randomUUID();
        var input = new ObjectMapper().readTree("{\"name\":\"test\"}");
        for (String token : new String[]{null,
                "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "test", "student"),
                "Bearer " + jwt.generateRefreshToken(UUID.randomUUID())}) {
            assertThatThrownBy(() -> controller.list(token)).isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> controller.discover(token)).isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> controller.create(token, provider, input)).isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> controller.update(token, provider, credential, input)).isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> controller.activate(token, provider, credential)).isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> controller.delete(token, provider, credential)).isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> controller.synchronize(token, provider)).isInstanceOf(BusinessException.class);
        }
        verifyNoInteractions(registry);
        String admin = "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "test", "admin");
        when(registry.save(provider, null, input)).thenReturn(credential);
        controller.list(admin);
        controller.discover(admin);
        assertThat(controller.create(admin, provider, input)).containsEntry("id", credential);
        controller.update(admin, provider, credential, input);
        controller.activate(admin, provider, credential);
        controller.delete(admin, provider, credential);
        controller.synchronize(admin, provider);
        verify(registry).save(provider, credential, input);
        verify(registry).activate(provider, credential);
        verify(registry).delete(provider, credential);
        verify(registry).retry(provider);
    }
}
