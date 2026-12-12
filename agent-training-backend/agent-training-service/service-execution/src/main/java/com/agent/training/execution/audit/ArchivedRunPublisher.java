package com.agent.training.execution.audit;

import com.agent.training.execution.dto.RunAuditNotice.Transport;
import com.agent.training.user.client.RunNotificationClient;
import com.agent.training.user.dto.ArchivedRunNotice;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** 轨迹提交后独立投递，等待网络确认时不持有数据库锁。 */
@Component
@Slf4j
public class ArchivedRunPublisher {
    private final JdbcTemplate jdbc;
    private final RunNotificationClient users;
    private final RabbitTemplate rabbit;
    private final ObjectMapper json;
    private final Transport transport;

    public ArchivedRunPublisher(JdbcTemplate jdbc, RunNotificationClient users, RabbitTemplate rabbit,
                                ObjectMapper json, @Value("${workflow.notification.transport:feign}") Transport transport) {
        this.jdbc = jdbc;
        this.users = users;
        this.rabbit = rabbit;
        this.json = json;
        this.transport = transport;
    }

    @Scheduled(fixedDelayString="${workflow.notification.poll-ms:1000}")
    public void publish() {
        for (int i = 0; i < 32; i++) {
            var notices = jdbc.query("""
                    WITH next AS (SELECT trace_id FROM execution_notice_outbox WHERE available_at<=now()
                        ORDER BY available_at, trace_id LIMIT 1 FOR UPDATE SKIP LOCKED)
                    UPDATE execution_notice_outbox n SET available_at=now()+interval '30 seconds'
                    FROM next WHERE n.trace_id=next.trace_id
                    RETURNING n.trace_id,n.recipient_id,n.task_id,n.status,n.occurred_at
                    """, (row, index) -> new ArchivedRunNotice(1, row.getObject(1, UUID.class),
                    row.getObject(2, UUID.class), row.getObject(3, UUID.class), row.getString(4),
                    row.getObject(5, OffsetDateTime.class)));
            if (notices.isEmpty()) return;
            var notice = notices.get(0);
            try {
                if (transport == Transport.RABBITMQ) sendRabbit(notice);
                else if (!notice.traceId().equals(users.deliver(notice))) throw new IllegalStateException("通知回执不匹配");
                jdbc.update("DELETE FROM execution_notice_outbox WHERE trace_id=?", notice.traceId());
            } catch (Exception failure) {
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                // 超时也可能已经送达。保留不可变事件，接收方按 traceId 去重。
                log.warn("归档通知待补投 traceId={}, cause={}", notice.traceId(), failure.getClass().getSimpleName());
                return;
            }
        }
    }

    private void sendRabbit(ArchivedRunNotice notice) throws Exception {
        var correlation = new CorrelationData(UUID.randomUUID().toString());
        var message = MessageBuilder.withBody(json.writeValueAsBytes(notice)).setContentType("application/json")
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT).setMessageId(notice.traceId().toString()).build();
        rabbit.send("", ArchivedRunNotice.QUEUE, message, correlation);
        if (!correlation.getFuture().get(3, TimeUnit.SECONDS).isAck() || correlation.getReturned() != null) {
            throw new IllegalStateException("归档通知未获路由确认");
        }
    }
}
