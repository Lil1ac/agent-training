package com.agent.training.resource.nativeflow;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/** 按凭据共享配额。两次 Lua 执行分别完成预占和结算，上游调用不占用 Redis 连接。 */
@Slf4j
@Component
@EnableConfigurationProperties(ModelQuota.Settings.class)
final class ModelQuota {
    @ConfigurationProperties(prefix = "workflow.model.quota")
    record Settings(boolean enabled, int concurrent, int reserved, long rpm, long tpm, long dailyTokens,
                    long sevenDayCredits) {
        Settings {
            if (concurrent < 0 || reserved < 0 || rpm < 0 || tpm < 0 || dailyTokens < 0 || sevenDayCredits < 0
                    || sevenDayCredits > Long.MAX_VALUE / 1_000_000 || concurrent > 0 && reserved >= concurrent) {
                throw new IllegalArgumentException("模型限额不能为负，交互预留须小于并发上限");
            }
        }
    }

    enum Outcome { CONFIRMED, ESTIMATED, REJECTED, UNKNOWN }

    record Ticket(UUID id, String model, Workload lane, OffsetDateTime at, long tokens, long micros) {}
    private static final ZoneOffset CAMPUS = ZoneOffset.ofHours(8);
    private static final DefaultRedisScript<Long> QUOTA = script("model-quota.lua");
    private static final DefaultRedisScript<Long> EXPIRE = script("model-quota-expire.lua");
    private final StringRedisTemplate redis;
    private final Settings limit;
    private final boolean ecnu;
    private final String prefix;

    private static DefaultRedisScript<Long> script(String name) {
        var script = new DefaultRedisScript<Long>();
        script.setLocation(new ClassPathResource("redis/" + name));
        script.setResultType(Long.class);
        return script;
    }

    ModelQuota(StringRedisTemplate redis, ModelEndpoint endpoint, Settings settings) {
        this.redis = redis;
        this.limit = settings;
        this.ecnu = endpoint.ecnu;
        try {
            var source = endpoint.base.replaceAll("/+$", "") + "\n" + endpoint.token;
            var digest = MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8));
            // 同一凭据下的模型共用分钟和费用窗口，脚本涉及的键也必须落在同一 Redis 槽。
            this.prefix = "training:quota:{" + HexFormat.of().formatHex(digest) + "}:";
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private List<String> keys(UUID id, String model, OffsetDateTime at) {
        // 结算时仍使用预占当时的日期和小时，不能把跨午夜的差额记到次日。
        return List.of(prefix + "call:" + id, prefix + "calls", prefix + "pending",
                prefix + "active:" + model, prefix + "background:" + model,
                prefix + "minute", prefix + "minute:tokens", prefix + "week", prefix + "week:micros",
                prefix + "day:" + at.toLocalDate().toEpochDay(), prefix + "hour:" + at.toEpochSecond() / 3600);
    }

    Ticket acquire(String model, Workload lane, int modelLimit, int input, int output, int timeoutSeconds) {
        if (!limit.enabled()) return null;
        if (lane == null || input < 0 || output < 0 || timeoutSeconds < 1 || timeoutSeconds > 60) {
            throw new IllegalArgumentException("缺少模型请求预算或调用来源");
        }
        int cap = limit.concurrent() == 0 ? modelLimit : Math.min(modelLimit, limit.concurrent());
        int background = Math.max(1, cap - limit.reserved());
        long tokens = (long) input + output;
        UUID id = UUID.randomUUID();
        var at = OffsetDateTime.now(CAMPUS);
        try {
            // 脚本明确尚未预占时才继续清理。沿用原准入的五秒时限，避免长时间独占 Redis。
            long start = System.nanoTime();
            do {
                long cost = ecnu ? micros(model, at, input, 0, output) : 0;
                Long result = redis.execute(QUOTA, keys(id, model, at), "acquire", id.toString(), model, lane.name(),
                        Long.toString(tokens), Long.toString(cost), Integer.toString(timeoutSeconds + 15),
                        Long.toString(at.toEpochSecond() / 3600), Integer.toString(cap), Integer.toString(background),
                        Long.toString(limit.rpm()), ceiling(limit.tpm(), tokens), ceiling(limit.dailyTokens(), tokens),
                        ceiling(ecnu ? limit.sevenDayCredits() * 1_000_000L : 0, cost));
                if (result == null || result == 0) throw new DirectModelClient.Busy();
                if (result == -1) continue;
                // 以 Redis TIME 为准。遇到整点或实例时钟偏差时重新选择计价时段和汇总键。
                at = Instant.EPOCH.plus(Math.abs(result), ChronoUnit.MICROS).atOffset(CAMPUS);
                if (result > 0) return new Ticket(id, model, lane, at, tokens, cost);
            } while (System.nanoTime() - start < 5_000_000_000L);
            throw new DirectModelClient.Busy();
        } catch (DirectModelClient.Busy busy) {
            throw busy;
        } catch (RuntimeException unavailable) {
            log.warn("模型配额暂不可用 cause={}", unavailable.getClass().getSimpleName());
            throw new DirectModelClient.Busy();
        }
    }

    // Redis 计数器是有符号 64 位整数，Lua 的 double 无法精确表示所有大额预算。
    private static String ceiling(long limit, long reservation) {
        return limit == 0 ? "" : Long.toString(limit - reservation);
    }

    void settle(Ticket ticket, Outcome outcome, JsonNode usage) {
        if (ticket == null) return;
        try {
            long tokens = ticket.tokens();
            long cost = ticket.micros();
            var state = outcome;
            if (outcome == Outcome.REJECTED) {
                tokens = 0;
                cost = 0;
            } else if (outcome == Outcome.CONFIRMED) {
                int input = reported(usage, "/prompt_tokens");
                int output = reported(usage, "/completion_tokens");
                int total = reported(usage, "/total_tokens");
                if (input >= 0 && output >= 0) {
                    tokens = (long) input + output;
                    int cached = reported(usage, "/prompt_tokens_details/cached_tokens");
                    if (cached < 0) cached = reported(usage, "/prompt_cache_hit_tokens");
                    if (cached < 0 || cached > input) cached = 0;
                    if (ecnu) cost = micros(ticket.model(), ticket.at(), input, cached, output);
                } else {
                    // 缺少可拆分的用量时保留保守价格。无用量的成功响应仍应释放并发。
                    if (total >= 0) tokens = total;
                    state = Outcome.ESTIMATED;
                }
            }
            Long result = redis.execute(QUOTA, keys(ticket.id(), ticket.model(), ticket.at()),
                    "settle", ticket.id().toString(), ticket.model(), ticket.lane().name(),
                    Long.toString(tokens), Long.toString(cost), state.name());
            if (result == null || result < 0) log.warn("模型用量预占记录缺失 requestId={}", ticket.id());
        } catch (RuntimeException failed) {
            // 上游已经执行。保留原始预占和租约，不让账本写失败触发平台再次调用模型。
            log.warn("模型用量结算待核对 requestId={} cause={}", ticket.id(), failed.getClass().getSimpleName());
        }
    }

    private static int reported(JsonNode usage, String path) {
        if (usage == null) return -1;
        var value = usage.at(path);
        return value.isIntegralNumber() && value.canConvertToInt() && value.intValue() >= 0 ? value.intValue() : -1;
    }

    /** 校方 2026-12-15 计价快照。用整数微 credits 避免小数累加误差，不代表校方账户实际余额。 */
    static long micros(String model, OffsetDateTime at, int input, int cached, int output) {
        if (model.equals("ecnu-embedding-small") || model.equals("ecnu-rerank")) return 50_000;
        var local = at.withOffsetSameInstant(CAMPUS);
        boolean peak = local.getDayOfWeek().getValue() <= 5 && local.getHour() >= 8 && local.getHour() < 22;
        long price = model.equals("ecnu-max") ? 300 : 80;
        return (peak ? 2 : 1) * ((input - cached) * price + cached * (price / 10) + output * price * 4);
    }

    @Scheduled(fixedDelay = 300000, initialDelay = 30000)
    void prune() {
        if (!limit.enabled()) return;
        try {
            // 即使原进程退出，其他实例仍能标记租约过期的调用。并发位在准入时独立按时间释放。
            var pending = prefix + "pending";
            var ids = redis.opsForZSet().range(pending, 0, 255);
            if (ids == null || ids.isEmpty()) return;
            var keys = new ArrayList<String>(ids.size() + 1);
            keys.add(pending);
            for (var id : ids) keys.add(prefix + "call:" + id);
            redis.execute(EXPIRE, keys, ids.toArray());
        } catch (RuntimeException unavailable) {
            log.warn("模型配额租约检查暂缓 cause={}", unavailable.getClass().getSimpleName());
        }
    }
}
