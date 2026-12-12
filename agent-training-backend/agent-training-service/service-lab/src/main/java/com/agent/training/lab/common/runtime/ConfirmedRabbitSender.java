package com.agent.training.lab.common.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
public class ConfirmedRabbitSender {
    private final RabbitTemplate rabbit;
    private final ObjectMapper mapper;

    public void send(String queue, UUID messageId, UUID attempt, Object notice) throws Exception {
        var correlation = new CorrelationData(attempt.toString());
        var message = MessageBuilder.withBody(mapper.writeValueAsBytes(notice))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).setMessageId(messageId.toString())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT).build();
        rabbit.send("", queue, message, correlation);
        // mandatory return 先于同一消息的 confirm，两个条件共同证明消息已路由。
        if (!correlation.getFuture().get(3, TimeUnit.SECONDS).isAck() || correlation.getReturned() != null) {
            throw new IllegalStateException("消息未获路由确认");
        }
    }
}
