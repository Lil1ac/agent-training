package com.agent.training.user.notification;

import com.agent.training.user.dto.ArchivedRunNotice;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name="workflow.notification.transport", havingValue="rabbitmq")
@RequiredArgsConstructor
public class RunNotificationConsumer {
    private final RunInbox inbox;
    private final ObjectMapper json;

    @Bean
    Declarables notificationQueues() {
        String dead = ArchivedRunNotice.QUEUE + ".dead";
        return new Declarables(QueueBuilder.durable(dead).quorum().build(),
                QueueBuilder.durable(ArchivedRunNotice.QUEUE).quorum().withArgument("x-delivery-limit", 5)
                        .deadLetterExchange("").deadLetterRoutingKey(dead).build());
    }

    @RabbitListener(queues=ArchivedRunNotice.QUEUE)
    public void receive(Message message) throws Exception {
        // 收件箱写入提交成功后返回，监听容器才 ACK。
        inbox.receive(json.readValue(message.getBody(), ArchivedRunNotice.class));
    }
}
