package com.agent.training.execution.audit;

import com.agent.training.execution.client.LabRunAuditClient;
import com.agent.training.execution.converter.ExecutionTraceConverter;
import com.agent.training.execution.dto.RunAuditNotice;
import com.agent.training.execution.service.ExecutionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "workflow.run.audit-transport", havingValue = "rabbitmq")
@RequiredArgsConstructor
public class RunAuditConsumer {
    private final LabRunAuditClient lab;
    private final ExecutionService executions;
    private final ExecutionTraceConverter converter;
    private final ObjectMapper mapper;

    @Bean
    Declarables runAuditQueues() {
        // quorum 队列的投递上限也覆盖消费者反复崩溃造成的 broker 重投。
        return new Declarables(QueueBuilder.durable(RunAuditNotice.DEAD).quorum().build(),
                QueueBuilder.durable(RunAuditNotice.QUEUE).quorum().withArgument("x-delivery-limit", 5)
                        .deadLetterExchange("").deadLetterRoutingKey(RunAuditNotice.DEAD).build());
    }

    @RabbitListener(queues = RunAuditNotice.QUEUE)
    public void consume(Message message) throws Exception {
        var notice = mapper.readValue(message.getBody(), RunAuditNotice.class);
        if (notice.version() != RunAuditNotice.VERSION || notice.runId() == null) {
            throw new IllegalArgumentException("无法识别审计消息版本或运行 ID");
        }
        var id = notice.runId();
        log.info("收到运行审计 runId={}, redelivered={}", id, message.getMessageProperties().isRedelivered());
        var payload = lab.read(id);
        if (payload == null || !id.equals(payload.runId())) throw new IllegalStateException("审计载荷身份不匹配");
        if (payload.delivered()) return;
        if (payload.trace() == null || !id.equals(payload.trace().getId())) throw new IllegalStateException("缺少运行审计");
        // saveTrace 的代理事务返回时轨迹及节点快照已一起提交；回执失败允许同一通知再次进入。
        executions.saveTrace(converter.toEntity(payload.trace()));
        if (!id.equals(lab.persisted(id))) throw new IllegalStateException("Lab 未确认落库回执");
        // Spring AUTO 在监听方法正常返回后才向 broker 确认消费。
    }
}
