package com.agent.training.lab.common.runtime;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkflowModelQuotaTest {
    private final ModelQuotaProperties config = new ModelQuotaProperties(new WorkflowRunQueueProperties());
    private final Map<String, Object> llm = new HashMap<>(Map.of("type", "llm", "model", Map.of("provider", "p", "name", "m")));
    private final Map<String, Object> graph = Map.of("nodes", List.of(Map.of("id","1","data",Map.of("type","start")),
            Map.of("id","2","data",llm), Map.of("id","3","data",Map.of("type","end"))), "edges",
            List.of(Map.of("source","1","target","2"), Map.of("source","2","target","3")));
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);

    private WorkflowModelQuota quota() {
        config.setProvider("p");
        config.setModel("m");
        return new WorkflowModelQuota(config, redis);
    }

    @Test
    void reservesOneCallWhenTheInitialStepMustUseTheTargetModel() {
        var quota = quota();
        assertThat(quota.startsWithTargetModel(graph)).isTrue();
        assertThat(quota.startsWithTargetModel(Map.of("graph", graph))).isTrue();
        assertThat(quota.startsWithTargetModel(Map.of("workflow", Map.of("graph", graph)))).isTrue();
        assertThat(quota.startsWithTargetModel(Map.of("nodes", graph.get("nodes"), "edges", List.of()))).isFalse();
        assertThat(quota.startsWithTargetModel(Map.of("nodes", graph.get("nodes"), "edges", List.of(
                Map.of("source", "1", "target", "2"), Map.of("source", "1", "target", "3"))))).isFalse();
        llm.put("retry_config", Map.of("retry_enabled", true));
        assertThat(quota.startsWithTargetModel(graph)).isTrue();
        llm.put("retry_config", Map.of("retry_enabled", false));
        assertThat(quota.startsWithTargetModel(graph)).isTrue();
        llm.put("model", Map.of("provider", "other", "name", "m"));
        assertThat(quota.startsWithTargetModel(graph)).isFalse();
    }

    @Test
    void disabledPolicySkipsRedisAndOutageDefersProtectedWork() {
        var quota = quota();
        var run = UUID.randomUUID();
        assertThat(quota.waitMillis(run, graph)).isZero();
        verifyNoInteractions(redis);
        config.setEnabled(true);
        when(redis.execute(any(), anyList(), any(Object[].class)))
                .thenThrow(new RedisConnectionFailureException("isolated failure"));
        assertThat(quota.waitMillis(run, graph)).isPositive();
    }

    @Test
    void impossibleOrInapplicablePolicyCannotStart() {
        config.setEnabled(true);
        config.setProvider("p");
        config.setModel("m");
        config.setMaxRequests(1);
        config.setMaxTokens(5);
        config.setEstimatedTokens(6);
        assertThatThrownBy(config::validate).isInstanceOf(IllegalStateException.class);
        config.setEstimatedTokens(5);
        assertThatThrownBy(config::validate).isInstanceOf(IllegalStateException.class);
        config.getQueue().setEnabled(true);
        assertThatNoException().isThrownBy(config::validate);
    }
}
