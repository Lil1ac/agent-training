package com.agent.training.common.audit;

import java.util.UUID;

/**
 * 操作审计记录器。由各服务提供实现：user 服务落库，其他服务可经 Feign 调用 user 的审计接口。
 */
public interface AuditRecorder {

    /**
     * 记录一条操作审计。
     *
     * @param operatorId 操作人用户 ID，可从请求头 X-User-Id 获取，可为 null
     * @param action     操作类型
     * @param targetId   目标 ID（如用户 ID、任务 ID）
     * @param summary    摘要说明
     * @param ip         客户端 IP
     */
    void record(UUID operatorId, String action, String targetId, String summary, String ip);
}
