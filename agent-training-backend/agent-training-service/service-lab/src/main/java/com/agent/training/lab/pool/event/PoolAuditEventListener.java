package com.agent.training.lab.pool.event;

import com.agent.training.lab.pool.mapper.WorkflowAppPoolAuditMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 池审计写入：由 {@link org.springframework.context.ApplicationEventPublisher} 触发，避免 Service 与 Mapper 紧耦合。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class PoolAuditEventListener {

    private final WorkflowAppPoolAuditMapper workflowAppPoolAuditMapper;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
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
