package com.agent.training.lab.pool.event;

import com.agent.training.lab.pool.mapper.WorkflowAppPoolAuditMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 池审计写入：由 {@link org.springframework.context.ApplicationEventPublisher} 触发，避免 Service 与 Mapper 紧耦合。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class PoolAuditEventListener {

    private final WorkflowAppPoolAuditMapper workflowAppPoolAuditMapper;

    @EventListener
    public void onPoolAudit(PoolAuditEvent e) {
        try {
            workflowAppPoolAuditMapper.insertAudit(
                    e.appId(),
                    e.appMode(),
                    e.action(),
                    e.operatorUserId(),
                    e.reason(),
                    e.beforeStatus(),
                    e.afterStatus());
        } catch (Exception ex) {
            log.warn("写入池审计失败 action={} appId={} err={}", e.action(), e.appId(), ex.getMessage());
        }
    }
}
