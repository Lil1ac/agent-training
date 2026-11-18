package com.agent.training.task.service;

import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** 仅缓存不可变的学生版本正文。可见性与当前版本始终先由任务表决定。 */
@Slf4j
@Component
public class StudentSnapshotCache {
    public enum Mode { DATABASE, CACHE_ASIDE, PROTECTED }
    public record Published(TaskDTO snapshot) {}

    private static final Duration CONTENT_TTL = Duration.ofHours(1);
    private static final Duration LOCK_TTL = Duration.ofSeconds(2);
    private static final Duration WAIT_LIMIT = Duration.ofMillis(150);
    private static final DefaultRedisScript<Long> UNLOCK = new DefaultRedisScript<>(
            "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) end return 0", Long.class);

    private final Mode mode;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    // 同一实例的等待者共享不可变 JSON；每个 HTTP 响应仍有独立 DTO 和最新的展示顺序。
    private final ConcurrentHashMap<String, CompletableFuture<String>> reads = new ConcurrentHashMap<>();

    public StudentSnapshotCache(@Value("${task.student-snapshot.mode:DATABASE}") Mode mode,
                                StringRedisTemplate redis, ObjectMapper mapper) {
        this.mode = mode;
        this.redis = redis;
        this.mapper = mapper;
    }

    public static TaskDTO studentView(TaskDTO dto) {
        dto.setDifyGraph(null);
        dto.setDifyGraphUpdatedAt(null);
        return dto;
    }

    @TransactionalEventListener
    public void afterPublish(Published event) {
        if (mode != Mode.PROTECTED) return;
        TaskDTO snapshot = event.snapshot();
        String key = key(snapshot.getId(), snapshot.getPublishedVersionId());
        // 提交成功才预热；仅写本版本，迟到的发布回调不能覆盖新版本或改变下架状态。
        try {
            store(key, encode(studentView(snapshot)));
        } catch (RuntimeException error) {
            log.warn("学生快照预热失败，首读回源 taskId={}", snapshot.getId(), error);
        }
    }

    public TaskDTO read(TaskRepository task, Supplier<TaskDTO> source) {
        if (mode == Mode.DATABASE || task.getPublishedVersionId() == null) return studentView(source.get());
        String key = key(task.getId(), task.getPublishedVersionId());
        String json = mode == Mode.PROTECTED ? sharedRead(key, source) : readThrough(key, source);
        try {
            TaskDTO dto = mapper.readValue(json, TaskDTO.class);
            if (dto != null && task.getId().equals(dto.getId()) && task.getPublishedVersionId().equals(dto.getPublishedVersionId())) {
                dto.setSortOrder(task.getSortOrder());
                return studentView(dto);
            }
        } catch (JsonProcessingException invalid) {
            log.warn("学生快照缓存格式无效 taskId={}", task.getId());
        }
        TaskDTO fresh = studentView(source.get());
        store(key, encode(fresh));
        return fresh;
    }

    private String sharedRead(String key, Supplier<TaskDTO> source) {
        CompletableFuture<String> loading = new CompletableFuture<>();
        CompletableFuture<String> existing = reads.putIfAbsent(key, loading);
        if (existing != null) {
            try {
                return existing.join();
            } catch (CompletionException error) {
                if (error.getCause() instanceof RuntimeException cause) throw cause;
                throw error;
            }
        }
        try {
            String json = readThrough(key, source);
            loading.complete(json);
            return json;
        } catch (RuntimeException | Error error) {
            loading.completeExceptionally(error);
            throw error;
        } finally {
            reads.remove(key, loading);
        }
    }

    private String readThrough(String key, Supplier<TaskDTO> source) {
        String owner = null;
        String lockKey = key + ":lock";
        try {
            try {
                String cached = redis.opsForValue().get(key);
                if (cached != null) return cached;
                if (mode == Mode.PROTECTED) {
                    String token = UUID.randomUUID().toString();
                    if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lockKey, token, LOCK_TTL))) {
                        owner = token;
                        cached = redis.opsForValue().get(key);
                    } else {
                        cached = awaitFill(key);
                    }
                    if (cached != null) return cached;
                }
            } catch (DataAccessException unavailable) {
                // 只捕获 Redis 操作；快照读取自身失败时不能再执行第二次数据库查询。
                return encode(studentView(source.get()));
            }
            return loadAndStore(key, source);
        } finally {
            if (owner != null) {
                try {
                    redis.execute(UNLOCK, List.of(lockKey), owner);
                } catch (DataAccessException unavailable) {
                    log.debug("学生快照租约等待自动释放 key={}", key);
                }
            }
        }
    }

    private String awaitFill(String key) {
        long end = System.nanoTime() + WAIT_LIMIT.toNanos();
        while (System.nanoTime() < end) {
            try {
                Thread.sleep(5);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            }
            String cached = redis.opsForValue().get(key);
            if (cached != null) return cached;
        }
        // 持锁实例失联时只让本实例的一个请求回源，不无限等待 Redis 锁。
        return null;
    }

    private String loadAndStore(String key, Supplier<TaskDTO> source) {
        String json = encode(studentView(source.get()));
        store(key, json);
        return json;
    }

    private void store(String key, String json) {
        try {
            redis.opsForValue().set(key, json, CONTENT_TTL);
        } catch (DataAccessException unavailable) {
            log.debug("学生快照沿用数据库结果 key={}", key);
        }
    }

    private String encode(TaskDTO dto) {
        try {
            return mapper.writeValueAsString(dto);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("学生快照序列化失败", error);
        }
    }

    private static String key(UUID task, UUID version) {
        return "task:student-snapshot:v1:" + task + ":" + version;
    }
}
