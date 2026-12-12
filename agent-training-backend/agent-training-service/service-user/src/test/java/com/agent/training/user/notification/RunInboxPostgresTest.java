package com.agent.training.user.notification;

import com.agent.training.user.dto.ArchivedRunNotice;
import com.agent.training.user.dto.SubmissionNotice;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "LAB_RUN_TEST_JDBC_URL", matches = ".+")
class RunInboxPostgresTest {
    @Test
    void scopesReadsByRecipientAndKeepsReadStateAcrossRedelivery() throws Exception {
        var source = new PGSimpleDataSource();
        source.setURL(System.getenv("LAB_RUN_TEST_JDBC_URL"));
        source.setUser("postgres");
        source.setPassword(System.getenv("LAB_RUN_TEST_DB_PASSWORD"));
        var jdbc = new JdbcTemplate(source);
        String migration = new ClassPathResource("db/migration/V20261128_run_notifications.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        String submissionMigration = new ClassPathResource("db/migration/V20261130_submission_notifications.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        var inbox = new RunInbox(jdbc);
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        var notice = new ArchivedRunNotice(1, UUID.randomUUID(), alice, null, "UNKNOWN", OffsetDateTime.now());
        new TransactionTemplate(new JdbcTransactionManager(source)).executeWithoutResult(tx -> {
            // 用独立 schema 执行真实迁移；结束时连同夹具一起回滚。
            String schema = "inbox_test_" + UUID.randomUUID().toString().replace("-", "");
            jdbc.execute("CREATE SCHEMA " + schema);
            jdbc.execute("SET LOCAL search_path TO " + schema);
            jdbc.execute(migration);
            jdbc.execute(submissionMigration);
            inbox.receive(notice);
            inbox.read(bob, notice.traceId());
            assertThat(inbox.page(bob, 1).notices().getItems()).isEmpty();
            assertThat(inbox.unread(alice)).isOne();

            inbox.read(alice, notice.traceId());
            inbox.receive(notice);
            var page = inbox.page(alice, 1);
            assertThat(page.unread()).isZero();
            assertThat(page.notices().getTotal()).isOne();
            assertThat(page.notices().getItems()).singleElement().matches(RunInbox.Item::seen);
            // 同一答卷的回执与结果是两条通知。旧轨迹、其他收件人、重复投递三者均不串账。
            UUID task = UUID.randomUUID();
            var result = new SubmissionNotice(UUID.randomUUID(), notice.traceId(), task, null, alice,
                    SubmissionNotice.Kind.RESULT_READY, "PASSED", false, OffsetDateTime.now());
            var receipt = new SubmissionNotice(UUID.randomUUID(), notice.traceId(), task, null, alice,
                    SubmissionNotice.Kind.SUBMITTED, null, false, OffsetDateTime.now());
            inbox.receive(receipt);
            inbox.receive(result);
            inbox.read(bob, result.eventId());
            assertThat(inbox.unread(alice)).isEqualTo(2);
            inbox.read(alice, result.eventId());
            inbox.receive(result);
            assertThat(inbox.unread(alice)).isOne();
            assertThat(inbox.page(alice, 1).notices().getTotal()).isEqualTo(3);
            assertThat(inbox.page(bob, 1).notices().getTotal()).isZero();

            // 旧提醒可能已落库或仍在消息队列，两种来源都不产生教师待办。
            UUID legacy = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO user_submission_notice(event_id,recipient_id,submitted_run_id,task_id,kind,reviewed,occurred_at)
                    VALUES(?,?,?,?,'REVIEW_REQUIRED',false,now())
                    """, legacy, bob, notice.traceId(), task);
            var redelivery = new SubmissionNotice(UUID.randomUUID(), notice.traceId(), task, null, bob,
                    SubmissionNotice.Kind.REVIEW_REQUIRED, null, false, OffsetDateTime.now());
            inbox.receive(redelivery);
            assertThat(inbox.page(bob, 1).notices().getTotal()).isZero();
            assertThat(inbox.unread(bob)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM user_submission_notice WHERE recipient_id=?",
                    Integer.class, bob)).isOne();
            tx.setRollbackOnly();
        });
    }
}
