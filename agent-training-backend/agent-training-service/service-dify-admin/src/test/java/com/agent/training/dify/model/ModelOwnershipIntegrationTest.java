package com.agent.training.dify.model;

import com.agent.training.common.utils.JwtUtils;
import com.agent.training.dify.DifyAdminApplication;
import com.agent.training.dify.service.impl.StudentKnowledgeDatasetServiceImpl;
import com.agent.training.model.client.PlatformModelClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.ApplicationContext;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 使用受限资源账号启动整个应用，防止本地模型接口被同名 Feign 代理抢占。 */
@EnabledIfEnvironmentVariable(named = "ROLE_ISOLATION_TEST_JDBC_URL", matches = ".+")
@SpringBootTest(classes = DifyAdminApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.profiles.active=db-isolated", "spring.application.name=agent-service-dify-admin",
                "spring.cloud.nacos.config.enabled=false", "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.discovery.enabled=false", "spring.cloud.bootstrap.enabled=false",
                "spring.sql.init.mode=never", "dify.api.base-url=http://127.0.0.1:9",
                "models.runtime-url=http://127.0.0.1:9", "spring.data.redis.port=1"})
class ModelOwnershipIntegrationTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("ROLE_ISOLATION_TEST_JDBC_URL"));
        registry.add("spring.datasource.username", () -> "agent_dify_admin");
        registry.add("spring.datasource.password", () -> System.getenv("ROLE_ISOLATION_TEST_AGENT_DIFY_ADMIN_PASSWORD"));
    }

    @Autowired ApplicationContext context;
    @Autowired TestRestTemplate http;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;

    @Test
    void internalServiceTokenResolvesPersistedModelWithoutCredentials() {
        UUID provider = UUID.randomUUID(), model = UUID.randomUUID();
        jdbc.update("INSERT INTO platform_model_provider(id,provider,definition) VALUES (?,?,'{}')", provider, "test/" + provider);
        try {
            jdbc.update("INSERT INTO platform_workflow_model(id,provider_id,model_type,model,definition,available) "
                    + "VALUES (?,?,'text-embedding','embedding','{\"model\":\"embedding\"}',true)", model, provider);
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(jwt.generateServiceToken("agent-service-lab"));
            var result = http.exchange("/internal/models/text-embedding/" + model, HttpMethod.GET,
                    new HttpEntity<>(headers), String.class);
            assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(result.getBody()).contains(model.toString(), "embedding").doesNotContain("credentials", "encrypted");
        } finally {
            jdbc.update("DELETE FROM platform_workflow_model WHERE id=?", model);
            jdbc.update("DELETE FROM platform_model_provider WHERE id=?", provider);
        }
    }

    @Test
    void knowledgeUsesLocalModelContractWithoutAFeignRoundTrip() {
        assertThat(context.getBeansOfType(PlatformModelClient.class)).hasSize(1);
        assertThat(ReflectionTestUtils.getField(context.getBean(StudentKnowledgeDatasetServiceImpl.class), "models"))
                .isSameAs(context.getBean(InternalModelController.class));
    }

    @Test
    void canonicalAndLegacyRoutesKeepAuthenticationAndAdminAuthorization() {
        for (String prefix : new String[]{"/api/models/catalog", "/api/lab/model-catalog"}) {
            assertThat(http.getForEntity(prefix + "/llm", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(get(prefix + "/llm", "student").getStatusCode()).isEqualTo(HttpStatus.OK);
        }
        for (String path : new String[]{"/api/models/providers", "/api/lab/model-providers"}) {
            assertThat(get(path, "student").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(get(path, "admin").getStatusCode()).isEqualTo(HttpStatus.OK);
        }
        assertThat(get("/internal/models/text-embedding/" + UUID.randomUUID(), "admin").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private ResponseEntity<String> get(String path, String role) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(jwt.generateAccessToken(UUID.randomUUID(), "isolation", role));
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }
}
