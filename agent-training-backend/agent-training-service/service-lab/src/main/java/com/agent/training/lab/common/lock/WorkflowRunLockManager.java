package com.agent.training.lab.common.lock;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@Slf4j
@RequiredArgsConstructor
public class WorkflowRunLockManager {

    private static final String RUN_LOCK_KEY_PREFIX = "agent-training:workflow:run:";
    private static final Duration RUN_LOCK_TTL = Duration.ofSeconds(10);

    private final StringRedisTemplate stringRedisTemplate;

    public boolean tryAcquire(String lockKey) {
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(lockKey, "1", RUN_LOCK_TTL);
        return Boolean.TRUE.equals(locked);
    }

    public void release(String lockKey) {
        try {
            stringRedisTemplate.delete(lockKey);
        } catch (Exception e) {
            log.warn("释放运行锁失败 (不影响主流程): {}", e.getMessage());
        }
    }

    /** 当前是否持有运行锁（与 tryAcquire 使用同一 key）。 */
    public boolean isLocked(String lockKey) {
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(lockKey));
    }

    public String lockKeyForUser(String userId) {
        return RUN_LOCK_KEY_PREFIX + userId;
    }
}
