package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.mapper.WorkflowModelDefaultMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "MODEL_REGISTRY_TEST_JDBC_URL", matches = ".+")
class PlatformModelRegistryPostgresTest {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final String schema = "model_it_" + UUID.randomUUID().toString().replace("-", "");
    private final ModelCredentialCipher cipher = new ModelCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));
    private JdbcTemplate admin, jdbc;
    private AnnotationConfigApplicationContext context;
    private PlatformModelStore store;
    private PlatformModelRegistry registry;
    private DifyModelRuntimeClient runtime;
    private PlatformModelSynchronizer sync;
    private UUID providerId;

    @Configuration
    @EnableTransactionManagement
    static class TxConfiguration {}

    @BeforeEach
    void setup() throws Exception {
        var database = source();
        admin = new JdbcTemplate(database);
        admin.execute("CREATE SCHEMA " + schema);
        var isolated = source(); isolated.setCurrentSchema(schema);
        jdbc = new JdbcTemplate(isolated);
        String ddl = new ClassPathResource("db/migration/V20261116_model_ownership.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(ddl);
        jdbc.execute(ddl); // 升级脚本可安全重跑。
        context = new AnnotationConfigApplicationContext();
        context.register(TxConfiguration.class);
        context.registerBean(PlatformTransactionManager.class, () -> new JdbcTransactionManager(isolated));
        context.registerBean(PlatformModelStore.class, () -> new PlatformModelStore(jdbc, json));
        context.refresh();
        store = context.getBean(PlatformModelStore.class);
        runtime = mock(DifyModelRuntimeClient.class);
        registry = new PlatformModelRegistry(store, cipher, runtime, json);
        sync = new PlatformModelSynchronizer(store, cipher, runtime, json);
        when(runtime.discover()).thenReturn(json.readTree("""
                {"providers":[{"provider":"test/provider","label":{"en_US":"Test"},
                "supported_model_types":["llm","text-embedding"],
                "provider_credential_schema":{"credential_form_schemas":[{"variable":"api_key","type":"secret-input","required":true}]},
                "model_credential_schema":{"credential_form_schemas":[{"variable":"api_key","type":"secret-input","required":true}]},
                "models":[{"model":"existing","model_type":"llm","model_properties":{"mode":"chat"}}]}]}
                """));
        registry.discover();
        providerId = store.providers().get(0).id();
        clearInvocations(runtime);
    }

    @AfterEach
    void cleanup() {
        if (sync != null) sync.close();
        if (context != null) context.close();
        if (admin != null) admin.execute("DROP SCHEMA " + schema + " CASCADE");
    }

    @Test
    void savesEncryptedLocallyAndListsModelsWithoutContactingDify() throws Exception {
        UUID id = save("primary", "unit-secret");
        var persisted = store.requiredCredential(providerId, id);
        assertThat(persisted.encryptedCredentials()).doesNotContain("unit-secret");
        assertThat(cipher.decrypt(id, persisted.encryptedCredentials())).contains("unit-secret");
        assertThat(json.writeValueAsString(registry.list())).doesNotContain("unit-secret", "encryptedCredentials", "v1:");
        assertThat(store.provider(providerId).syncStatus()).isEqualTo("PENDING");
        var catalog = new WorkflowModelCatalog(store, mock(WorkflowModelDefaultMapper.class));
        assertThat(catalog.get("llm").models()).extracting(WorkflowModelCatalog.Model::model).containsExactly("existing");
        verifyNoInteractions(runtime);
        when(runtime.discover()).thenThrow(new IllegalStateException("offline"));
        assertThatThrownBy(registry::discover).isInstanceOf(BusinessException.class);
        assertThat(registry.list().providers()).hasSize(1);
    }

    @Test
    void retriesFailedSyncWithSameCredentialIdentityAndNeverExposesUpstreamError() throws Exception {
        UUID id = save("primary", "unit-secret");
        when(runtime.synchronize(any(), any())).thenThrow(new IllegalStateException("unit-secret"));
        sync.synchronizeNext();
        assertThat(store.provider(providerId).syncStatus()).isEqualTo("FAILED");
        assertThat(store.provider(providerId).syncError()).doesNotContain("unit-secret");
        doAnswer(call -> {
            JsonNode payload = call.getArgument(1);
            assertThat(payload.path("credentials").get(0).path("id").asText()).isEqualTo(id.toString());
            assertThat(payload.path("credentials").get(0).path("credentials").path("api_key").asText()).isEqualTo("unit-secret");
            return json.createObjectNode().put("revision", payload.path("revision").asLong()).set("models", json.createArrayNode());
        }).when(runtime).synchronize(any(), any());
        registry.retry(providerId);
        sync.synchronizeNext();
        assertThat(store.provider(providerId).syncStatus()).isEqualTo("SYNCED");
        assertThat(store.provider(providerId).syncedRevision()).isEqualTo(2);
    }

    @Test
    void staleResponseCannotMarkANewerCredentialChangeSynced() throws Exception {
        UUID id = save("primary", "old-secret");
        var old = store.claim();
        assertThat(store.claim()).isNull();
        registry.save(providerId, id, json.readTree("{\"name\":\"primary\",\"credentials\":{\"api_key\":\"new-secret\"}}"));
        store.finish(old, json.createArrayNode(), null);
        assertThat(store.provider(providerId).syncStatus()).isEqualTo("PENDING");
        assertThat(store.provider(providerId).syncedRevision()).isZero();
        assertThat(store.claim().provider().revision()).isEqualTo(2);
    }

    @Test
    void deletesWithTombstoneAndSelectsAnotherCredentialInTheSameScope() throws Exception {
        UUID first = save("first", "one"), second = save("second", "two");
        registry.delete(providerId, first);
        var tombstone = store.credentials(providerId).stream().filter(c -> c.id().equals(first)).findFirst().orElseThrow();
        assertThat(tombstone.deleted()).isTrue();
        assertThat(tombstone.encryptedCredentials()).isNull();
        assertThat(store.requiredCredential(providerId, second).active()).isTrue();
        assertThat(registry.list().providers().get(0).credentials()).hasSize(1);
        assertThatThrownBy(() -> registry.activate(UUID.randomUUID(), second)).isInstanceOf(BusinessException.class);
    }

    @Test
    void serializesConcurrentCredentialActivation() throws Exception {
        UUID a = save("first", "one"), b = save("second", "two");
        var threads = Executors.newFixedThreadPool(2);
        try {
            var first = threads.submit(() -> registry.activate(providerId, a));
            var second = threads.submit(() -> registry.activate(providerId, b));
            first.get(10, TimeUnit.SECONDS); second.get(10, TimeUnit.SECONDS);
            assertThat(store.credentials(providerId).stream().filter(PlatformModelStore.Credential::active)).hasSize(1);
            assertThat(store.provider(providerId).revision()).isEqualTo(4);
        } finally { threads.shutdownNow(); }
    }

    @Test
    void storesCustomModelAndRejectsUnknownCredentialFields() throws Exception {
        UUID id = registry.save(providerId, null, json.readTree("""
                {"name":"embedding","modelType":"text-embedding","modelName":"embed-1","credentials":{"api_key":"test"}}
                """));
        assertThat(store.models("text-embedding")).hasSize(1);
        assertThat(store.models("text-embedding").get(0).managed()).isTrue();
        assertThat(store.models("text-embedding").get(0).available()).isFalse();
        registry.save(providerId, id, json.readTree("{\"name\":\"renamed\"}"));
        assertThat(cipher.decrypt(id, store.requiredCredential(providerId, id).encryptedCredentials())).contains("test");
        assertThatThrownBy(() -> registry.save(providerId, null, json.readTree("""
                {"name":"bad","credentials":{"api_key":"test","unknown":"value"}}
                """))).isInstanceOf(BusinessException.class);
    }

    private UUID save(String name, String secret) {
        var request = json.createObjectNode().put("name", name);
        request.putObject("credentials").put("api_key", secret);
        return registry.save(providerId, null, request);
    }

    private PGSimpleDataSource source() {
        var ds = new PGSimpleDataSource();
        ds.setURL(System.getenv("MODEL_REGISTRY_TEST_JDBC_URL"));
        ds.setUser("postgres");
        // 本地临时 PostgreSQL 同样启用密码认证；测试凭据只从进程环境读取。
        ds.setPassword(System.getenv("MODEL_REGISTRY_TEST_DB_PASSWORD"));
        return ds;
    }
}
