package com.agent.training.lab.common.runtime;

import com.agent.training.execution.dto.RunAuditNotice;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "workflow.run.audit-transport", havingValue = "rabbitmq")
public class RabbitAuditSender {
    private final RabbitTemplate rabbit;
    private final ObjectMapper mapper;
    private final String routingKey;

    public RabbitAuditSender(RabbitTemplate rabbit, ObjectMapper mapper,
                             @Value("${workflow.run.audit-routing-key:" + RunAuditNotice.QUEUE + "}") String routingKey) {
        this.rabbit = rabbit;
        this.mapper = mapper;
        this.routingKey = routingKey;
    }

    public void send(UUID runId, UUID attempt) throws Exception {
        var correlation = new CorrelationData(attempt.toString());
        var message = MessageBuilder.withBody(mapper.writeValueAsBytes(new RunAuditNotice(RunAuditNotice.VERSION, runId)))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).setMessageId(runId.toString())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT).build();
        rabbit.send("", routingKey, message, correlation);
        // mandatory return 先于同一消息的 confirm。仅 broker ack 且没有退回才记为已发送。
        var confirm = correlation.getFuture().get(3, TimeUnit.SECONDS);
        if (!confirm.isAck() || correlation.getReturned() != null) {
            throw new IllegalStateException("审计消息未获确认或未路由到队列");
        }
    }
}
