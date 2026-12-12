package com.agent.training.user.notification;

import com.agent.training.user.dto.SubmissionNotice;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class SubmissionNoticeConsumer {
    private final RunInbox inbox;
    private final ObjectMapper json;

    @Bean
    Declarables submissionNoticeQueues() {
        String queue = SubmissionNotice.QUEUE;
        String dead = queue + ".dead";
        return new Declarables(QueueBuilder.durable(dead).quorum().build(),
                QueueBuilder.durable(queue).quorum().withArgument("x-delivery-limit", 5)
                        .deadLetterExchange("").deadLetterRoutingKey(dead).build());
    }

    @RabbitListener(queues = SubmissionNotice.QUEUE)
    public void receive(Message message) throws Exception {
        inbox.receive(json.readValue(message.getBody(), SubmissionNotice.class));
    }
}
