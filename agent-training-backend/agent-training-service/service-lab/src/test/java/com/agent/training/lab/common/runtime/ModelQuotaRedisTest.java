package com.agent.training.lab.common.runtime;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "LAB_QUOTA_TEST_REDIS_PORT", matches = "\\d+")
class ModelQuotaRedisTest {
    private final String key = "lab-quota-test:" + UUID.randomUUID();
    private final RedisScript<Long> script = RedisScript.of(new ClassPathResource("redis/reserve-model-quota.lua"), Long.class);
    private LettuceConnectionFactory factory;
    private StringRedisTemplate redis;

    @BeforeEach
    void connect() {
        factory = new LettuceConnectionFactory("127.0.0.1", Integer.parseInt(System.getenv("LAB_QUOTA_TEST_REDIS_PORT")));
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
    }

    @AfterEach
    void close() {
        redis.delete(key);
        factory.destroy();
    }

    private long reserve(String run, int windowMs, int requests, int tokens) {
        return redis.execute(script, List.of(key), run, Integer.toString(windowMs), Integer.toString(requests),
                Integer.toString(tokens), "100");
    }

    @Test
    void racingForLastTokenBudgetHasOneWinnerAndRefusalsDoNotConsumeRequests() throws Exception {
        var start = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(8);
        try {
            var attempts = IntStream.range(0, 16).mapToObj(i -> workers.submit(() -> {
                start.await();
                return reserve("run-" + i, 3600000, 16, 100);
            })).toList();
            start.countDown();
            int winner = -1;
            for (int i = 0; i < attempts.size(); i++) {
                if (attempts.get(i).get(5, TimeUnit.SECONDS) == 0) {
                    assertThat(winner).isEqualTo(-1);
                    winner = i;
                }
            }
            assertThat(winner).isNotNegative();
            assertThat(reserve("run-" + winner, 3600000, 16, 100)).isZero();
            assertThat(redis.opsForHash().entries(key)).containsEntry("requests", "1").containsEntry("tokens", "100");
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    void onlyOneInvocationCanRedeemTheRunReservation() {
        assertThat(reserve("run", 3600000, 2, 200)).isZero();
        assertThat(call("run", "first")).isZero();
        // Redis 已扣但回执丢失时，同一插件调用 ID 重查不重复扣。
        assertThat(call("run", "first")).isZero();
        assertThat(call("run", "retry")).isZero();
        assertThat(call("run", "loop")).isPositive();
        assertThat(redis.opsForHash().entries(key)).containsEntry("requests", "2").containsEntry("tokens", "200");
    }

    @Test
    void callsFromComplexGraphsShareCapacityWithUndispatchedRuns() {
        assertThat(call("complex", "left")).isZero();
        assertThat(reserve("simple", 3600000, 2, 200)).isZero();
        assertThat(call("complex", "right")).isPositive();
        assertThat(call("simple", "only")).isZero();
        assertThat(redis.opsForHash().entries(key)).containsEntry("requests", "2");
    }

    private long call(String run, String attempt) {
        return redis.execute(script, List.of(key), run, "3600000", "2", "200", "100", "call:" + attempt);
    }

    @Test
    void requestLimitDoesNotConsumeTokensAndExpiredReservationNeedsFreshCapacity() throws Exception {
        assertThat(reserve("first", 2000, 1, 500)).isZero();
        assertThat(reserve("first", 2000, 2, 500)).isNegative();
        long wait = reserve("second", 2000, 1, 500);
        assertThat(wait).isBetween(1L, 2000L);
        assertThat(redis.opsForHash().entries(key)).containsEntry("requests", "1").containsEntry("tokens", "100");
        Thread.sleep(wait + 20);
        assertThat(reserve("second", 2000, 1, 500)).isZero();
        assertThat(reserve("first", 2000, 1, 500)).isPositive();
    }
}
