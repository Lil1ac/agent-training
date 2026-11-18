package com.agent.training.task;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.dify.dto.DifyAppSummary;
import com.dify.infra.console.config.DifyAuthenticatedFeignConfig;
import com.dify.infra.console.config.DifyFeignConfig;
import com.dify.infra.console.config.DifyFeignErrorDecoder;
import com.dify.infra.console.manager.DifyAuthManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Retryer;
import feign.codec.ErrorDecoder;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.FeignClientFactory;
import org.springframework.cloud.openfeign.FeignClientSpecification;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.env.MapPropertySource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class FeignConfigurationIsolationTest {
    @Test
    void internalClientsAndDifyLoginNeverInheritAuthenticatedSdkRetryAndDecoder() {
        var candidates = new ClassPathScanningCandidateComponentProvider(true)
                .findCandidateComponents("com.dify.infra.console.config");
        assertThat(candidates).extracting(definition -> definition.getBeanClassName())
                .doesNotContain(DifyFeignConfig.class.getName(), DifyFeignErrorDecoder.class.getName());
        var clients = new FeignClientFactory();
        try (var parent = new AnnotationConfigApplicationContext()) {
            parent.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test",
                    Map.of("spring.application.name", "service-task")));
            parent.registerBean(ObjectMapper.class, () -> new ObjectMapper());
            // 测试替身不经过字段注入；这里只验证客户端配置的作用域。
            parent.getBeanFactory().registerSingleton("jwtUtils", mock(JwtUtils.class));
            parent.getBeanFactory().registerSingleton("difyAuthManager", mock(DifyAuthManager.class));
            parent.refresh();
            clients.setApplicationContext(parent);
            clients.setConfigurations(List.of(
                    new FeignClientSpecification("platform", "test", new Class<?>[]{FeignInnerConfig.class}),
                    new FeignClientSpecification("dify", "test", new Class<?>[]{DifyFeignConfig.class, DifyAuthenticatedFeignConfig.class}),
                    new FeignClientSpecification("login", "test", new Class<?>[]{})));

            assertThat(clients.getInstance("platform", Retryer.class)).isSameAs(Retryer.NEVER_RETRY);
            assertThat(clients.getInstance("platform", ErrorDecoder.class)).isNotInstanceOf(DifyFeignErrorDecoder.class);
            assertThat(clients.getInstance("dify", ErrorDecoder.class)).isInstanceOf(DifyFeignErrorDecoder.class);
            assertThat(clients.getInstance("dify", Retryer.class)).isInstanceOf(Retryer.Default.class);
            assertThat(clients.getInstance("login", ErrorDecoder.class)).isNull();
            assertThat(parent.getBeansOfType(Retryer.class)).isEmpty();
            assertThat(parent.getBeansOfType(ErrorDecoder.class)).isEmpty();
        } finally {
            clients.destroy();
        }
    }

    @Test
    void platformAppSummaryAcceptsSdkFieldsWithoutImportingSdkModel() throws Exception {
        DifyAppSummary app = new ObjectMapper().readValue("""
                {"id":"app-id","name":"教学任务","mode":"workflow","icon":"book","api_base_url":"unused"}
                """, DifyAppSummary.class);
        assertThat(app.getId()).isEqualTo("app-id");
        assertThat(app.getName()).isEqualTo("教学任务");
        assertThat(app.getMode()).isEqualTo("workflow");
    }
}
