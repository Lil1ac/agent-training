package com.agent.training.resource.nativeflow;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class ModelQuotaTest {
    private final ModelEndpoint endpoint = new ModelEndpoint("", "", "", "", 1L, "quota-fixture", "ecnu-plus");

    @Test void campusCostsDistinguishPeakCachingAndPerCallPrices() {
        var peak = OffsetDateTime.parse("2026-12-15T08:00:00+08:00");
        assertThat(ModelQuota.micros("ecnu-plus", peak, 100, 50, 5)).isEqualTo(12000);
        assertThat(ModelQuota.micros("ecnu-max", peak.withHour(22), 100, 50, 5)).isEqualTo(22500);
        assertThat(ModelQuota.micros("ecnu-plus", peak.plusDays(4), 100, 50, 5)).isEqualTo(6000);
        assertThat(ModelQuota.micros("ecnu-embedding-small", peak, 100, 50, 5)).isEqualTo(50000);
        assertThat(ModelQuota.micros("ecnu-rerank", peak, 100, 50, 5)).isEqualTo(50000);
    }

    @Test void explicitlyDisabledQuotaSkipsRedis() {
        var redis = mock(StringRedisTemplate.class);
        var quota = new ModelQuota(redis, endpoint, new ModelQuota.Settings(false, 0, 1, 0, 0, 0, 0));
        var ticket = quota.acquire(endpoint.name, Workload.INTERACTIVE, 5, 1, 1, 50);
        assertThat(ticket).isNull();
        quota.settle(ticket, ModelQuota.Outcome.CONFIRMED, null);
        verifyNoInteractions(redis);
    }

    @Test void redisFailureBlocksAdmissionButDoesNotRetryCompletedInference() {
        var redis = mock(StringRedisTemplate.class, invocation -> {
            throw new RedisConnectionFailureException("quota-fixture");
        });
        var quota = new ModelQuota(redis, endpoint, new ModelQuota.Settings(true, 0, 1, 0, 0, 0, 0));
        assertThatThrownBy(() -> quota.acquire(endpoint.name, Workload.INTERACTIVE, 5, 1, 1, 50))
                .isInstanceOf(DirectModelClient.Busy.class);
        // 上游已经执行过，结算失败不得变成调用失败，避免调用方重发。
        var ticket = new ModelQuota.Ticket(UUID.randomUUID(), endpoint.name, Workload.INTERACTIVE,
                OffsetDateTime.now(), 2, 400);
        assertThatCode(() -> quota.settle(ticket, ModelQuota.Outcome.CONFIRMED, null)).doesNotThrowAnyException();
    }
}
