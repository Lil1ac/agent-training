package com.agent.training.lab.common.runtime;

import com.agent.training.execution.dto.RunAuditNotice;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@ConditionalOnProperty(name = "workflow.run.audit-transport", havingValue = "rabbitmq")
public class RabbitAuditSender {
    private final ConfirmedRabbitSender sender;
    private final String routingKey;

    public RabbitAuditSender(ConfirmedRabbitSender sender,
                            @Value("${workflow.run.audit-routing-key:" + RunAuditNotice.QUEUE + "}") String routingKey) {
        this.sender = sender;
        this.routingKey = routingKey;
    }

    public void send(UUID runId, UUID attempt) throws Exception {
        sender.send(routingKey, runId, attempt, new RunAuditNotice(RunAuditNotice.VERSION, runId));
    }
}
