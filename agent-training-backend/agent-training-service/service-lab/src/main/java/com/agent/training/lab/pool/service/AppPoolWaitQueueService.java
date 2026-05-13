package com.agent.training.lab.pool.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class AppPoolWaitQueueService {

    private static final String KEY_PREFIX = "agent-training:pool:wait:";
    private static final String DROPPED_KEY_PREFIX = "agent-training:pool:wait:dropped:";
    private static final String USER_MARKER_KEY_PREFIX = "agent-training:pool:wait:user:";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public int enqueue(String appMode, UUID userId, Duration timeout) {
        QueueItem item = new QueueItem();
        item.setUserId(userId.toString());
        item.setAppMode(appMode);
        item.setExpireAtMs(System.currentTimeMillis() + timeout.toMillis());
        try {
            String key = queueKey(appMode);
            String markerKey = userMarkerKey(appMode, userId);
            Boolean firstEnqueue = stringRedisTemplate.opsForValue().setIfAbsent(markerKey, "1", timeout);
            if (!Boolean.TRUE.equals(firstEnqueue)) {
                Long currentSize = stringRedisTemplate.opsForList().size(key);
                return currentSize == null ? 1 : Math.toIntExact(currentSize);
            }
            String payload = objectMapper.writeValueAsString(item);
            Long size = stringRedisTemplate.opsForList().rightPush(key, payload);
            stringRedisTemplate.expire(key, timeout.multipliedBy(2));
            return size == null ? 1 : Math.toIntExact(size);
        } catch (Exception ex) {
            log.warn("入队失败 appMode={} userId={} err={}", appMode, userId, ex.getMessage());
            return -1;
        }
    }

    public UUID pollNextValidUser(String appMode) {
        String key = queueKey(appMode);
        while (true) {
            String raw = stringRedisTemplate.opsForList().leftPop(key);
            if (raw == null || raw.isBlank()) {
                return null;
            }
            try {
                QueueItem item = objectMapper.readValue(raw, QueueItem.class);
                if (item.getExpireAtMs() > System.currentTimeMillis()) {
                    UUID userId = UUID.fromString(item.getUserId());
                    stringRedisTemplate.delete(userMarkerKey(appMode, userId));
                    return userId;
                }
                stringRedisTemplate.delete(userMarkerKey(appMode, UUID.fromString(item.getUserId())));
                stringRedisTemplate.opsForValue().increment(droppedKey(appMode));
            } catch (Exception ex) {
                log.debug("跳过无效排队项: {}", ex.getMessage());
            }
        }
    }

    public long getQueueSize(String appMode) {
        Long size = stringRedisTemplate.opsForList().size(queueKey(appMode));
        return size == null ? 0L : size;
    }

    public long getDroppedCount(String appMode) {
        String raw = stringRedisTemplate.opsForValue().get(droppedKey(appMode));
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private static String queueKey(String appMode) {
        return KEY_PREFIX + appMode;
    }

    private static String droppedKey(String appMode) {
        return DROPPED_KEY_PREFIX + appMode;
    }

    private static String userMarkerKey(String appMode, UUID userId) {
        return USER_MARKER_KEY_PREFIX + appMode + ":" + userId;
    }

    @Data
    private static class QueueItem {
        private String userId;
        private String appMode;
        private long expireAtMs;
    }
}
