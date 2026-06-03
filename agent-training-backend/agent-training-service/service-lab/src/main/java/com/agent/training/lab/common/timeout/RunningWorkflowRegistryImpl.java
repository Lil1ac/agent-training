package com.agent.training.lab.common.timeout;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Redis 实现的运行中工作流登记，支持多实例部署。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class RunningWorkflowRegistryImpl implements RunningWorkflowRegistry {

    private static final String KEY = "agent-training:running-workflows";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public void register(RunningWorkflowRegistration registration) {
        if (registration == null || registration.getUserId() == null) {
            throw new IllegalArgumentException("运行登记缺少 userId");
        }
        RunningWorkflowEntry e = new RunningWorkflowEntry();
        e.setUserId(registration.getUserId());
        e.setTaskId(registration.getTaskId());
        e.setStartTimeMs(System.currentTimeMillis());
        e.setDifyTaskId(null);
        e.setDifyApiKey(registration.getDifyApiKey());
        e.setAppId(registration.getAppId());
        e.setAppMode(registration.getAppMode());
        write(registration.getUserId(), e);
    }

    @Override
    public void updateDifyTaskId(UUID userId, String difyTaskId) {
        if (difyTaskId == null || difyTaskId.isBlank()) {
            return;
        }
        RunningWorkflowEntry e = read(userId);
        if (e != null) {
            e.setDifyTaskId(difyTaskId);
            write(userId, e);
        }
    }

    @Override
    public void unregister(UUID userId) {
        stringRedisTemplate.opsForHash().delete(KEY, userId.toString());
    }

    @Override
    public boolean isRunning(UUID userId) {
        if (userId == null) {
            return false;
        }
        return Boolean.TRUE.equals(stringRedisTemplate.opsForHash().hasKey(KEY, userId.toString()));
    }

    @Override
    public RunningWorkflowEntry get(UUID userId) {
        if (userId == null) {
            return null;
        }
        return read(userId);
    }

    @Override
    public List<RunningWorkflowEntry> listTimedOut(int timeoutMinutes) {
        long deadline = System.currentTimeMillis() - timeoutMinutes * 60L * 1000L;
        List<RunningWorkflowEntry> out = new ArrayList<>();
        Map<Object, Object> all = stringRedisTemplate.opsForHash().entries(KEY);
        for (Object value : all.values()) {
            try {
                RunningWorkflowEntry e = objectMapper.readValue(String.valueOf(value), RunningWorkflowEntry.class);
                if (e.getStartTimeMs() < deadline) {
                    out.add(e);
                }
            } catch (Exception ex) {
                log.warn("解析运行登记失败，已忽略: {}", ex.getMessage());
            }
        }
        return out;
    }

    private void write(UUID userId, RunningWorkflowEntry e) {
        try {
            stringRedisTemplate.opsForHash().put(KEY, userId.toString(), objectMapper.writeValueAsString(e));
        } catch (Exception ex) {
            throw new IllegalStateException("写入运行登记失败: " + ex.getMessage(), ex);
        }
    }

    private RunningWorkflowEntry read(UUID userId) {
        Object raw = stringRedisTemplate.opsForHash().get(KEY, userId.toString());
        if (raw == null) {
            return null;
        }
        try {
            return objectMapper.readValue(String.valueOf(raw), RunningWorkflowEntry.class);
        } catch (Exception ex) {
            log.warn("读取运行登记失败 userId={}: {}", userId, ex.getMessage());
            return null;
        }
    }
}
