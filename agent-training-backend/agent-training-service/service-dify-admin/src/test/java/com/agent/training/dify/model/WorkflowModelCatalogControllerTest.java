package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class WorkflowModelCatalogControllerTest {
    @Test
    void settingDefaultRequiresAnAdminAccessToken() {
        var catalog = mock(WorkflowModelCatalog.class);
        var jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
        var controller = new WorkflowModelCatalogController(catalog, jwt);
        var model = new WorkflowModelCatalog.Selection("provider", "model");
        var userId = UUID.randomUUID();

        for (String invalid : new String[]{
                null, "Bearer " + jwt.generateAccessToken(userId, "test", "student"),
                "Bearer " + jwt.generateRefreshToken(userId)}) {
            assertThatExceptionOfType(BusinessException.class)
                    .isThrownBy(() -> controller.setDefault("llm", model, invalid))
                    .extracting(BusinessException::getCode).isEqualTo(403);
        }
        verifyNoInteractions(catalog);

        controller.setDefault("llm", model, "Bearer " + jwt.generateAccessToken(userId, "test", "admin"));

        verify(catalog).setDefault("llm", model);
    }
}
