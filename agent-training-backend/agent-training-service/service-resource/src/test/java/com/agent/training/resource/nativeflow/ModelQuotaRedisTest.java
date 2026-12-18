package com.agent.training.resource.nativeflow;

import com.agent.training.workflow.client.NodeRuntimeClient.Message;
import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
import com.agent.training.workflow.client.NodeRuntimeClient.Prompt;
import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

/** 两个独立的 Redis 连接争抢同一凭据池，每个用例只清理自己的随机池。 */
@EnabledIfEnvironmentVariable(named = "MODEL_QUOTA_TEST_REDIS_PORT", matches = "[0-9]+")
class ModelQuotaRedisTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static LettuceConnectionFactory first, second;
    private static StringRedisTemplate redis, peer;
    private final Set<String> prefixes = new HashSet<>();
    private final ModelEndpoint endpoint = new ModelEndpoint("", "", "", "", 1L, UUID.randomUUID().toString(), "ecnu-plus");
    private String prefix;

    @BeforeAll static void connect() {
        int port = Integer.parseInt(System.getenv("MODEL_QUOTA_TEST_REDIS_PORT"));
        first = new LettuceConnectionFactory("127.0.0.1", port);
        second = new LettuceConnectionFactory("127.0.0.1", port);
        first.afterPropertiesSet();
        second.afterPropertiesSet();
        redis = new StringRedisTemplate(first);
        peer = new StringRedisTemplate(second);
    }

    @AfterAll static void disconnect() {
        if (first != null) first.destroy();
        if (second != null) second.destroy();
    }

    private String register(ModelEndpoint source) throws Exception {
        var bytes = (source.base + "\n" + source.token).getBytes(StandardCharsets.UTF_8);
        var pool = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        var key = "training:quota:{" + pool + "}:";
        prefixes.add(key);
        return key;
    }

    @BeforeEach void open() throws Exception {
        prefix = register(endpoint);
    }

    @AfterEach void cleanPools() {
        for (String pool : prefixes) {
            var keys = new ArrayList<String>();
            try (var cursor = redis.scan(ScanOptions.scanOptions().match(pool + "*").count(100).build())) {
                cursor.forEachRemaining(keys::add);
            }
            if (!keys.isEmpty()) redis.delete(keys);
        }
    }

    private ModelQuota service(int concurrency, int reserved, long rpm, long tpm, long daily) {
        return new ModelQuota(redis, endpoint, new ModelQuota.Settings(true, concurrency, reserved, rpm, tpm, daily, 0));
    }

    private ModelQuota.Ticket chat(ModelQuota quota, Workload lane, int count) {
        return quota.acquire("ecnu-plus", lane, 5, count, 0, 50);
    }

    private Map<String, String> call(ModelQuota.Ticket ticket) {
        return redis.<String, String>opsForHash().entries(prefix + "call:" + ticket.id());
    }

    private String dayKey(ModelQuota.Ticket ticket) {
        var day = ticket.at().withOffsetSameInstant(ZoneOffset.ofHours(8)).toLocalDate().toEpochDay();
        return prefix + "day:" + day;
    }

    private long dailyTokens(ModelQuota.Ticket ticket) {
        return Long.parseLong(redis.opsForValue().get(dayKey(ticket)));
    }

    @Test void twoResourcesShareSlotsAndCannotSpendTheInteractiveReserve() throws Exception {
        var limits = new ModelQuota.Settings(true, 4, 1, 0, 0, 0, 0);
        var one = new ModelQuota(redis, endpoint, limits);
        var two = new ModelQuota(peer, endpoint, limits);
        var executor = Executors.newFixedThreadPool(10);
        var accepted = new ConcurrentLinkedQueue<ModelQuota.Ticket>();
        var gate = new CyclicBarrier(10);
        try {
            var futures = new ArrayList<Future<?>>();
            for (int i = 0; i < 10; i++) {
                var current = i % 2 == 0 ? one : two;
                futures.add(executor.submit(() -> {
                    gate.await(8, TimeUnit.SECONDS);
                    try {
                        accepted.add(chat(current, Workload.GRADING, 20));
                    } catch (DirectModelClient.Busy expected) { /* 其余请求应被拒绝 */ }
                    return null;
                }));
            }
            for (var future : futures) future.get(15, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
        assertThat(accepted).hasSize(3);
        var foreground = chat(two, Workload.INTERACTIVE, 10);
        assertThatThrownBy(() -> chat(one, Workload.INTERACTIVE, 2)).isInstanceOf(DirectModelClient.Busy.class);
        assertThat(dailyTokens(foreground)).isEqualTo(70);
        one.settle(foreground, ModelQuota.Outcome.CONFIRMED, JSON.readTree("""
                {"prompt_tokens":4,"completion_tokens":1,"prompt_tokens_details":{"cached_tokens":2}}
                """));
        two.settle(foreground, ModelQuota.Outcome.REJECTED, null);
        long cost = ModelQuota.micros(foreground.model(), foreground.at(), 4, 2, 1);
        assertThat(dailyTokens(foreground)).isEqualTo(65);
        assertThat(call(foreground)).containsEntry("state", "CONFIRMED").containsEntry("tokens", "5")
                .containsEntry("micros", Long.toString(cost)).doesNotContainValue(endpoint.token);
        String hour = prefix + "hour:" + foreground.at().toEpochSecond() / 3600;
        assertThat(redis.<String, String>opsForHash().entries(hour))
                .containsEntry("ecnu-plus:INTERACTIVE:tokens", "5")
                .containsEntry("ecnu-plus:INTERACTIVE:micros", Long.toString(cost))
                .containsEntry("ecnu-plus:INTERACTIVE:requests", "1");
        assertThat(redis.getExpire(hour)).isPositive();
        assertThat(redis.getExpire(prefix + "call:" + foreground.id())).isPositive();
    }

    @Test void concurrencyIsPerModelButTokenLimitFollowsTheCredentialAcrossModels() throws Exception {
        var limits = new ModelQuota.Settings(true, 1, 0, 0, 10, 0, 0);
        var quota = new ModelQuota(redis, endpoint, limits);
        var chat = quota.acquire("ecnu-plus", Workload.INTERACTIVE, 5, 2, 6, 50);
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 1)).isInstanceOf(DirectModelClient.Busy.class);
        assertThatThrownBy(() -> quota.acquire("ecnu-rerank", Workload.GRADING, 2, 3, 0, 12))
                .isInstanceOf(DirectModelClient.Busy.class);
        var index = quota.acquire("ecnu-embedding-small", Workload.INDEX, 4, 2, 0, 15);
        quota.settle(index, ModelQuota.Outcome.CONFIRMED, JSON.readTree("{\"total_tokens\":1}"));
        assertThat(call(index)).containsEntry("state", "ESTIMATED").containsEntry("tokens", "1");
        assertThat(dailyTokens(chat)).isEqualTo(9);
        var other = new ModelEndpoint("", "", "", "", 1L, UUID.randomUUID().toString(), "ecnu-plus");
        String isolated = register(other);
        assertThat(redis.hasKey(isolated + "calls")).isFalse();
        assertThat(chat(new ModelQuota(peer, other, limits), Workload.INTERACTIVE, 10)).isNotNull();
    }

    private void expire(String index, ModelQuota.Ticket ticket) {
        // 只把当前请求的时间分数移到过去，让真实 Lua 执行窗口回收，无需等待一分钟或七天。
        assertThat(redis.opsForZSet().add(prefix + index, ticket.id().toString(), 1)).isFalse();
    }

    @Test void unknownSpendDoesNotGetRefundedWhenConcurrencyLeaseExpires() {
        var quota = service(1, 0, 0, 0, 25);
        var first = chat(quota, Workload.GRADING, 20);
        quota.settle(first, ModelQuota.Outcome.UNKNOWN, null);
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 1)).isInstanceOf(DirectModelClient.Busy.class);
        expire("active:ecnu-plus", first);
        expire("background:ecnu-plus", first);
        var second = chat(quota, Workload.GRADING, 3);
        quota.settle(second, ModelQuota.Outcome.CONFIRMED, null);
        assertThat(call(first)).containsEntry("state", "UNKNOWN");
        assertThat(call(second)).containsEntry("state", "ESTIMATED");
        assertThat(dailyTokens(second)).isEqualTo(23);
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 3)).isInstanceOf(DirectModelClient.Busy.class);
        assertThat(chat(quota, Workload.INTERACTIVE, 2)).isNotNull();
    }

    @Test void abandonedLeaseDoesNotPermitLateRefund() {
        var quota = service(1, 0, 0, 0, 10);
        var ticket = chat(quota, Workload.INTERACTIVE, 8);
        expire("active:ecnu-plus", ticket);
        expire("pending", ticket);
        redis.opsForHash().put(prefix + "call:" + ticket.id(), "lease_until", "1");
        quota.prune();
        quota.settle(ticket, ModelQuota.Outcome.REJECTED, null);
        assertThat(call(ticket)).containsEntry("state", "UNKNOWN").containsEntry("tokens", "8");
        assertThat(chat(quota, Workload.INTERACTIVE, 2)).isNotNull();
    }

    @Test void rollingWindowCountsUpstreamRefusalsButReleasesTheirTokens() {
        var quota = service(4, 0, 2, 10, 0);
        var first = chat(quota, Workload.INTERACTIVE, 9);
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 2)).isInstanceOf(DirectModelClient.Busy.class);
        quota.settle(first, ModelQuota.Outcome.REJECTED, null);
        assertThat(call(first)).containsEntry("tokens", "0").containsEntry("micros", "0");
        var second = chat(quota, Workload.INTERACTIVE, 10);
        quota.settle(second, ModelQuota.Outcome.REJECTED, null);
        assertThat(dailyTokens(second)).isZero();
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 1)).isInstanceOf(DirectModelClient.Busy.class);
        expire("minute", first);
        var third = chat(quota, Workload.INTERACTIVE, 10);
        expire("minute", second);
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 1)).isInstanceOf(DirectModelClient.Busy.class);
        expire("minute", third);
        assertThat(chat(quota, Workload.INTERACTIVE, 10)).isNotNull();
    }

    @Test void settlementAfterLeaseExpiryIsConservativeEvenBeforeTheScheduledJob() {
        var quota = service(1, 0, 0, 0, 10);
        var ticket = chat(quota, Workload.INTERACTIVE, 9);
        redis.opsForHash().put(prefix + "call:" + ticket.id(), "lease_until", "1");
        quota.settle(ticket, ModelQuota.Outcome.REJECTED, null);
        assertThat(call(ticket)).containsEntry("state", "UNKNOWN");
        assertThat(dailyTokens(ticket)).isEqualTo(9);
        assertThat(redis.hasKey(prefix + "pending")).isFalse();
    }

    @Test void losingPartOfTheWeekCannotResetItsBudget() {
        var quota = service(4, 0, 0, 0, 0);
        var first = chat(quota, Workload.INTERACTIVE, 10);
        quota.settle(first, ModelQuota.Outcome.CONFIRMED, null);
        redis.delete(prefix + "week:micros");
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 1)).isInstanceOf(DirectModelClient.Busy.class);
        assertThat(redis.opsForZSet().size(prefix + "calls")).isEqualTo(1);
    }

    @Test void damagedHourlySummaryCannotCauseAPartialRefund() {
        var quota = service(4, 0, 0, 10, 10);
        var first = chat(quota, Workload.INTERACTIVE, 10);
        redis.opsForValue().set(prefix + "hour:" + first.at().toEpochSecond() / 3600, "invalid");
        quota.settle(first, ModelQuota.Outcome.REJECTED, null);
        assertThat(call(first)).containsEntry("state", "PENDING");
        assertThat(redis.opsForHash().get(prefix + "minute:tokens", "total")).isEqualTo("10");
        assertThat(redis.opsForHash().get(prefix + "week:micros", "total")).isEqualTo(Long.toString(first.micros()));
        assertThat(dailyTokens(first)).isEqualTo(10);
    }

    @Test void removesMoreThanOneBatchOfExpiredCallsBeforeSpendingTheWeeklyBudget() {
        // 用独立池构造较长停机后积压的过期记录，不实际等待七天。
        var seed = new org.springframework.data.redis.core.script.DefaultRedisScript<>("""
                for i = 1, 4096 do
                    redis.call('ZADD', KEYS[1], i, i)
                    redis.call('HSET', KEYS[2], i, 50000)
                end
                return redis.call('HSET', KEYS[2], 'total', 4096 * 50000)
                """, Long.class);
        redis.execute(seed, List.of(prefix + "week", prefix + "week:micros"));
        var quota = new ModelQuota(redis, endpoint, new ModelQuota.Settings(true, 0, 1, 0, 0, 0, 1));
        var ticket = chat(quota, Workload.INTERACTIVE, 5);
        assertThat(redis.opsForZSet().size(prefix + "week")).isEqualTo(1L);
        assertThat(redis.opsForHash().get(prefix + "week:micros", "total")).isEqualTo(Long.toString(ticket.micros()));
    }

    @Test void settlingAnExpiredMinuteCannotRefundCurrentRequests() {
        var quota = service(4, 0, 0, 10, 0);
        var earlier = chat(quota, Workload.INTERACTIVE, 10);
        expire("minute", earlier);
        var later = chat(quota, Workload.INTERACTIVE, 10);
        quota.settle(earlier, ModelQuota.Outcome.REJECTED, null);
        assertThat(dailyTokens(later)).isEqualTo(10);
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 1)).isInstanceOf(DirectModelClient.Busy.class);
    }

    @Test void enablingACapUsesExistingCallsAndDeniedRequestsAreNotCharged() {
        var quota = service(0, 1, 0, 0, 0);
        var first = chat(quota, Workload.GRADING, 8);
        quota.settle(first, ModelQuota.Outcome.CONFIRMED, null);
        var limited = service(0, 1, 2, 10, 10);
        assertThatThrownBy(() -> chat(limited, Workload.GRADING, 3)).isInstanceOf(DirectModelClient.Busy.class);
        assertThat(chat(limited, Workload.INTERACTIVE, 2)).isNotNull();
        assertThat(redis.opsForZSet().size(prefix + "calls")).isEqualTo(2L);
    }

    @Test void dailyBudgetUsesExactIntegerComparisonBeyondLuaDoublePrecision() {
        long limit = (1L << 53) + 1;
        var quota = service(4, 0, 0, 0, limit);
        var ticket = chat(quota, Workload.INTERACTIVE, 1);
        redis.opsForValue().increment(dayKey(ticket), limit - 2);
        assertThat(chat(quota, Workload.INTERACTIVE, 1)).isNotNull();
        assertThat(dailyTokens(ticket)).isEqualTo(limit);
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 1)).isInstanceOf(DirectModelClient.Busy.class);
    }

    @Test void sevenDayCreditsAreSharedAcrossModelsAndExpirePerCall() {
        var quota = new ModelQuota(redis, endpoint, new ModelQuota.Settings(true, 0, 1, 0, 0, 0, 1));
        var calls = new ArrayList<ModelQuota.Ticket>();
        for (int i = 0; i < 20; i++) {
            var ticket = quota.acquire("ecnu-embedding-small", Workload.INDEX, 4, 5, 0, 15);
            quota.settle(ticket, ModelQuota.Outcome.CONFIRMED, null);
            calls.add(ticket);
        }
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 5)).isInstanceOf(DirectModelClient.Busy.class);
        assertThatThrownBy(() -> quota.acquire("ecnu-rerank", Workload.GRADING, 2, 20, 0, 12))
                .isInstanceOf(DirectModelClient.Busy.class);
        expire("week", calls.get(0));
        assertThat(quota.acquire("ecnu-rerank", Workload.GRADING, 2, 20, 0, 12)).isNotNull();
        assertThatThrownBy(() -> chat(quota, Workload.INTERACTIVE, 5)).isInstanceOf(DirectModelClient.Busy.class);
    }

    @Test void upstreamSeesTheReservationBeforeInferenceAndActualUsageAfterwards() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var custom = new ModelEndpoint("http://127.0.0.1:" + server.getAddress().getPort(),
                "a", UUID.randomUUID().toString(), "", 1, "", "");
        String pool = register(custom);
        var seen = new AtomicInteger();
        server.createContext("/chat/completions", exchange -> {
            try (exchange) {
                var calls = peer.opsForZSet().range(pool + "calls", 0, -1);
                if (calls.size() == 1 && "PENDING".equals(peer.opsForHash().get(pool + "call:" + calls.iterator().next(), "state"))) {
                    seen.incrementAndGet();
                }
                var response = """
                        {"choices":[{"message":{"content":"回答"}}],"usage":{"prompt_tokens":12,"completion_tokens":2}}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        try {
            var quota = new ModelQuota(redis, custom, new ModelQuota.Settings(true, 2, 1, 1, 0, 0, 0));
            var model = new DirectModelClient(JSON, custom, "", quota);
            var prompt = new Prompt(UUID.randomUUID(), model.binding("llm"), List.of(new Message("user", "提问")),
                    Map.of("max_tokens", 24), Workload.GRADING, OutputContract.TEXT);
            assertThat(model.complete(prompt).text()).isEqualTo("回答");
            assertThatThrownBy(() -> model.complete(prompt)).isInstanceOf(DirectModelClient.Busy.class);
            assertThat(seen).hasValue(1);
            var calls = redis.opsForZSet().range(pool + "calls", 0, -1);
            assertThat(calls).hasSize(1);
            assertThat(redis.<String, String>opsForHash().entries(pool + "call:" + calls.iterator().next()))
                    .containsEntry("workload", "GRADING").containsEntry("state", "CONFIRMED")
                    .containsEntry("tokens", "14").containsEntry("micros", "0");
        } finally {
            server.stop(0);
        }
    }
}
