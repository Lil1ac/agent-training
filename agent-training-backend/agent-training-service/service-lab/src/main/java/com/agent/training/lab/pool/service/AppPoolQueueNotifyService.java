package com.agent.training.lab.pool.service;

import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
@Slf4j
@RequiredArgsConstructor
public class AppPoolQueueNotifyService {

    private static final String PENDING_KEY_PREFIX = "agent-training:pool:notify:pending:";
    private static final Duration PENDING_TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate stringRedisTemplate;
    private final Map<UUID, List<SseEmitter>> emittersByUser = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID userId) {
        SseEmitter emitter = new SseEmitter(70_000L);
        emittersByUser.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>()).add(emitter);
        emitter.onTimeout(() -> removeEmitter(userId, emitter));
        emitter.onCompletion(() -> removeEmitter(userId, emitter));
        emitter.onError(ex -> removeEmitter(userId, emitter));
        try {
            emitter.send(SseEmitter.event().name("ready").data("{\"status\":\"subscribed\"}"));
            String pendingAppMode = getAndDeletePending(userId);
            if (pendingAppMode != null) {
                emitter.send(SseEmitter.event().name("slot_available").data(slotAvailablePayload(pendingAppMode)));
                emitter.complete();
                removeEmitter(userId, emitter);
            }
        } catch (IOException e) {
            removeEmitter(userId, emitter);
        }
        return emitter;
    }

    public void notifySlotAvailable(UUID userId, String appMode) {
        List<SseEmitter> emitters = emittersByUser.get(userId);
        if (emitters == null || emitters.isEmpty()) {
            stringRedisTemplate.opsForValue().set(pendingKey(userId), appMode, PENDING_TTL);
            return;
        }
        String payload = slotAvailablePayload(appMode);
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name("slot_available").data(payload));
                emitter.complete();
            } catch (IOException ex) {
                emitter.completeWithError(ex);
            }
        }
        emittersByUser.remove(userId);
    }

    private void removeEmitter(UUID userId, SseEmitter emitter) {
        List<SseEmitter> list = emittersByUser.get(userId);
        if (list == null) {
            return;
        }
        list.remove(emitter);
        if (list.isEmpty()) {
            emittersByUser.remove(userId);
        }
    }

    private static String slotAvailablePayload(String appMode) {
        return "{\"type\":\"slot_available\",\"appMode\":\"" + appMode + "\"}";
    }

    private String getAndDeletePending(UUID userId) {
        String key = pendingKey(userId);
        String appMode = stringRedisTemplate.opsForValue().get(key);
        if (appMode != null) {
            stringRedisTemplate.delete(key);
        }
        return appMode;
    }

    private static String pendingKey(UUID userId) {
        return PENDING_KEY_PREFIX + userId;
    }
}
