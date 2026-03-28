package com.agent.training.lab.common.lock;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * 工作流运行互斥锁管理器。
 * <p>
 * 安全保障：
 * <ul>
 *   <li>加锁时存入随机 Token 标识持有者</li>
 *   <li>释放时通过 Lua 脚本原子校验 Token 后删除，防止误释放他人锁</li>
 *   <li>TTL 设置为 5 分钟（覆盖绝大多数工作流运行时长），运行结束后主动释放</li>
 * </ul>
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class WorkflowRunLockManager {

    private static final String RUN_LOCK_KEY_PREFIX = "agent-training:workflow:run:";
    private static final Duration RUN_LOCK_TTL = Duration.ofMinutes(5);

    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class
    );

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 封装锁的 key 与持有者 token，释放时需传回此对象以验证身份。
     */
    @Getter
    public static class LockHandle {
        private final String key;
        private final String token;

        LockHandle(String key, String token) {
            this.key = key;
            this.token = token;
        }
    }

    /**
     * 尝试获取运行锁，成功返回 {@link LockHandle}，失败返回 {@code null}。
     */
    public LockHandle tryAcquire(String lockKey) {
        String token = UUID.randomUUID().toString();
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(lockKey, token, RUN_LOCK_TTL);
        if (Boolean.TRUE.equals(locked)) {
            return new LockHandle(lockKey, token);
        }
        return null;
    }

    /**
     * 通过 Lua 脚本原子释放锁：仅当存储值与持有者 token 一致时才删除，
     * 防止因 TTL 过期后新持有者的锁被旧持有者误删。
     */
    public void release(LockHandle handle) {
        if (handle == null) return;
        try {
            Long result = stringRedisTemplate.execute(RELEASE_SCRIPT, List.of(handle.getKey()), handle.getToken());
            if (result != null && result == 0L) {
                log.warn("锁已不属于当前持有者（可能已过期被重新获取） key={}", handle.getKey());
            }
        } catch (Exception e) {
            log.warn("释放运行锁失败 (不影响主流程) key={}: {}", handle.getKey(), e.getMessage());
        }
    }

    /** 检查锁是否存在（用于预检接口，不关心持有者身份）。 */
    public boolean isLocked(String lockKey) {
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(lockKey));
    }

    public String lockKeyForUser(String userId) {
        return RUN_LOCK_KEY_PREFIX + userId;
    }

    /**
     * 运维补偿：在 DB 池已回收僵死槽位或强制释放后，清除该用户的运行互斥锁键。
     * 不校验 Token，仅用于消除「PostgreSQL 已 idle 但 Redis 仍持有 run 锁 / 运行登记」的漂移。
     */
    public void forceClearRunLockForUser(UUID userId) {
        if (userId == null) {
            return;
        }
        String key = lockKeyForUser(userId.toString());
        try {
            Boolean deleted = stringRedisTemplate.delete(key);
            if (Boolean.TRUE.equals(deleted)) {
                log.info("补偿清除运行互斥锁 userId={}", userId);
            }
        } catch (Exception e) {
            log.warn("补偿清除运行互斥锁失败 userId={}: {}", userId, e.getMessage());
        }
    }
}
