package com.agent.training.lab.common.timeout;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存实现的运行中工作流登记，单用户单 run。生产可换为 Redis。
 */
@Component
public class RunningWorkflowRegistryImpl implements RunningWorkflowRegistry {

    private final Map<UUID, RunningWorkflowEntry> byUser = new ConcurrentHashMap<>();

    @Override
    public void register(UUID userId, UUID taskId, String difyApiKey) {
        RunningWorkflowEntry e = new RunningWorkflowEntry();
        e.setUserId(userId);
        e.setTaskId(taskId);
        e.setStartTimeMs(System.currentTimeMillis());
        e.setDifyTaskId(null);
        e.setDifyApiKey(difyApiKey);
        byUser.put(userId, e);
    }

    @Override
    public void updateDifyTaskId(UUID userId, String difyTaskId) {
        RunningWorkflowEntry e = byUser.get(userId);
        if (e != null && difyTaskId != null && !difyTaskId.isBlank()) {
            e.setDifyTaskId(difyTaskId);
        }
    }

    @Override
    public void unregister(UUID userId) {
        byUser.remove(userId);
    }

    @Override
    public List<RunningWorkflowEntry> listTimedOut(int timeoutMinutes) {
        long deadline = System.currentTimeMillis() - timeoutMinutes * 60L * 1000L;
        List<RunningWorkflowEntry> out = new ArrayList<>();
        for (RunningWorkflowEntry e : byUser.values()) {
            if (e.getStartTimeMs() < deadline) {
                out.add(e);
            }
        }
        return out;
    }
}
