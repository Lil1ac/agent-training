package com.agent.training.lab.pool.event;

import java.util.UUID;

/**
 * App 池侧运维操作已发生，由监听器落库审计（与业务事务解耦、便于扩展订阅方）。
 */
public record PoolAuditEvent(
        String appId,
        String appMode,
        String action,
        UUID operatorUserId,
        String reason,
        String beforeStatus,
        String afterStatus) {
}
