package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.runtime.student.StudentRunStore;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;

/** 真 PostgreSQL 验证跨实例竞争，测试数据只写随机隔离 schema。 */
@EnabledIfEnvironmentVariable(named = "LAB_RUN_TEST_JDBC_URL", matches = ".+")
class WorkflowRunQueuePostgresTest {
    private final String schema = "lab_queue_it_" + UUID.randomUUID().toString().replace("-", "");
    private JdbcTemplate admin;
    private JdbcTemplate jdbc;
    private AnnotationConfigApplicationContext context;
    private WorkflowRunStore runs;
    private WorkflowRunQueueStore queue;
    private WorkflowRunQueueProperties settings;

    @BeforeEach
    void setUp() throws Exception {
        PGSimpleDataSource source = source();
        admin = new JdbcTemplate(source);
        admin.execute("CREATE SCHEMA " + schema);
        source.setCurrentSchema(schema);
        jdbc = new JdbcTemplate(source);
        for (String file : new String[]{"schema.sql", "db/migration/V20261111_add_workflow_run.sql",
                "db/migration/V20261112_add_workflow_stop.sql", "db/migration/V20261114_add_run_queue.sql"}) {
            jdbc.execute(new ClassPathResource(file).getContentAsString(StandardCharsets.UTF_8));
        }
        settings = new WorkflowRunQueueProperties();
        settings.setEnabled(true);
        settings.setMaxWaiting(2);
        settings.setMaxActive(1);
        context = new AnnotationConfigApplicationContext();
        context.register(Transactions.class);
        context.registerBean(PlatformTransactionManager.class, () -> new JdbcTransactionManager(source));
        context.registerBean(WorkflowRunStore.class, () -> new WorkflowRunStore(jdbc, new ObjectMapper(), 10));
        context.registerBean(WorkflowRunQueueStore.class, () -> new WorkflowRunQueueStore(jdbc,
                context.getBean(WorkflowRunStore.class), settings));
        context.registerBean(StudentRunStore.class, () -> new StudentRunStore(jdbc,
                new ObjectMapper(), context.getBean(WorkflowRunStore.class), settings));
        context.refresh();
        runs = context.getBean(WorkflowRunStore.class);
        queue = context.getBean(WorkflowRunQueueStore.class);
    }

    @AfterEach
    void cleanup() {
        if (context != null) context.close();
        if (admin != null) admin.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void queuedRunKeepsItsAcceptedTaskVersionAfterProgressReset() {
        var student = progress();
        UUID accepted = UUID.randomUUID();
        student.setTaskVersionId(accepted);
        var run = enqueue(student);
        jdbc.update("UPDATE student_workflow SET task_version_id=?,graph_revision=graph_revision+1 WHERE id=?",
                UUID.randomUUID(),student.getId());
        var claim = queue.claim();
        assertThat(claim.runId()).isEqualTo(run.id());
        assertThat(queue.beginDispatch(claim)).isTrue();
        assertThat(students().claim().run().taskVersionId()).isEqualTo(accepted);
    }

    @Test
    void concurrentAdmissionsUseAllAvailableSlotsBeforeRejecting() throws Exception {
        settings.setMaxWaiting(32);
        settings.setMaxActive(8);
        UUID task = UUID.randomUUID();
        var students = java.util.stream.IntStream.range(0, 50).mapToObj(i -> progress(task)).toList();
        var start = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(8);
        try {
            var results = students.stream().map(student -> workers.submit(() -> {
                start.await();
                try {
                    enqueue(student);
                    return true;
                } catch (BusinessException error) {
                    assertThat(error.getErrorCode()).isEqualTo("run_queue_full");
                    return false;
                }
            })).toList();
            start.countDown();
            int admitted = 0;
            for (var result : results) if (result.get(10, TimeUnit.SECONDS)) admitted++;
            // 派发器尚未运行。受理应能预留 8 个执行位，并保留 32 个等待位置。
            assertThat(admitted).as("admitted before the dispatcher runs").isEqualTo(40);
            assertThat(countStatus("CLAIMED")).isEqualTo(8);
            assertThat(countStatus("QUEUED")).isEqualTo(32);
            assertThat(countStatus("RUNNING")).isZero();
            var metrics = new WorkflowRunMetrics(jdbc);
            assertThat(metrics.snapshot().queued()).isEqualTo(32);
            assertThat(metrics.snapshot().claimed()).isEqualTo(8);
            assertThat(metrics.snapshotForTask(task).waiting()).isEqualTo(32);
            assertThat(metrics.snapshotForTask(task).running()).isZero();

            var firstEight = jdbc.queryForList("SELECT id FROM lab_workflow_run ORDER BY run_sequence LIMIT 8", UUID.class);
            for (UUID id : firstEight) {
                var claim = queue.claim();
                assertThat(claim.runId()).isEqualTo(id);
                assertThat(queue.beginDispatch(claim)).isTrue();
            }
            assertThat(queue.claim()).isNull();
            assertThat(countStatus("RUNNING")).isEqualTo(8);
            assertThat(countStatus("QUEUED")).isEqualTo(32);
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    void reservedRunCanBeClaimedWhileNewReservationSkipsLockedBudget() throws Exception {
        var reserved = enqueue(progress());
        var waiting = enqueue(progress());
        assertThat(reserved.status()).isEqualTo(WorkflowRun.Status.CLAIMED);
        assertThat(waiting.status()).isEqualTo(WorkflowRun.Status.QUEUED);

        var worker = Executors.newSingleThreadExecutor();
        try (var holder = jdbc.getDataSource().getConnection()) {
            holder.setAutoCommit(false);
            try (var statement = holder.createStatement()) {
                statement.execute("SELECT id FROM lab_run_queue_control WHERE id=1 FOR UPDATE");
            }

            var firstClaim = worker.submit(queue::claim).get(5, TimeUnit.SECONDS);
            assertThat(firstClaim.runId()).isEqualTo(reserved.id());
            assertThat(queue.beginDispatch(firstClaim)).isTrue();
            succeed(students().claim());

            // 新占位仍受预算锁保护。派发器本次轮询跳过，下次轮询再领取。
            assertThat(worker.submit(queue::claim).get(5, TimeUnit.SECONDS)).isNull();
            assertThat(countStatus("CLAIMED")).isZero();
            assertThat(countStatus("QUEUED")).isEqualTo(1);

            holder.commit();
            assertThat(worker.submit(queue::claim).get(5, TimeUnit.SECONDS).runId()).isEqualTo(waiting.id());
        } finally {
            worker.shutdownNow();
        }
    }

    @Test
    void expiredClaimCanRecoverButFencedWorkerCannotDispatchAgain() {
        // 只推进本隔离库里这一行的租约，避免两次入队或建连耗时超过一秒导致误判。
        settings.setClaimSeconds(60);
        settings.setMaxWaitSeconds(300);
        var run = enqueue(progress());
        var abandoned = queue.claim();
        enqueue(progress());
        enqueue(progress());
        assertThat(abandoned.runId()).isEqualTo(run.id());
        assertThat(queue.claim()).isNull();
        assertThat(jdbc.update("""
                UPDATE lab_workflow_run SET queue_claim_until=statement_timestamp()-interval '1 second'
                WHERE id=? AND status='CLAIMED' AND queue_claim_token=? AND queue_claim_until>statement_timestamp()
                """, run.id(), abandoned.token())).isOne();
        var recovered = queue.claim();
        assertThat(recovered.runId()).isEqualTo(run.id());
        assertThat(recovered.token()).isNotEqualTo(abandoned.token());
        assertThat(countStatus("QUEUED")).isEqualTo(2);
        assertThat(queue.beginDispatch(abandoned)).isFalse();
        assertThat(queue.beginDispatch(recovered)).isTrue();
        assertThat(queue.beginDispatch(recovered)).isFalse();
        assertThat(jdbc.queryForObject("SELECT queue_claim_until IS NULL FROM lab_workflow_run WHERE id=?",
                Boolean.class, run.id())).isTrue();
        assertThat(queue.claim()).isNull(); // 已跨过发起屏障的任务不能靠租约自动重跑。
        assertThat(runs.find(run.id(),run.userId(),run.mode()).status()).isEqualTo(WorkflowRun.Status.RUNNING);
    }

    @Test
    void stopBeforeDispatchCancelsWithoutEngineAndCannotBeOverwritten() {
        var run = enqueue(progress());
        var claim = queue.claim();
        runs.requestStop(run.id());
        assertThat(queue.beginDispatch(claim)).isFalse();
        var cancelled = runs.find(run.id(),run.userId(),run.mode());
        assertThat(cancelled.status()).isEqualTo(WorkflowRun.Status.STOPPED);
        assertThat(cancelled.terminalEvent()).contains("queue_cancelled");
        assertThat(students().claim()).isNull();
        assertThat(queue.claim()).isNull();
    }

    @Test
    void waitingDeadlineEndsTheRunWithoutDispatchAndFreesTheQueue() throws Exception {
        settings.setMaxWaitSeconds(1);
        var expired = enqueue(progress());
        var waiting = enqueue(progress());
        Thread.sleep(1100);
        assertThat(queue.claim()).isNull();
        for (var run : java.util.List.of(expired, waiting)) {
            var result = runs.find(run.id(), run.userId(), run.mode());
            assertThat(result.status()).isEqualTo(WorkflowRun.Status.FAILED);
            assertThat(result.terminalEvent()).contains("run_queue_timeout");
        }
        assertThat(enqueue(progress()).status()).isEqualTo(WorkflowRun.Status.CLAIMED);
    }

    @Test
    void anotherInstanceCanReadOrderedProgressAndTerminalFromTheDatabase() {
        var run = enqueue(progress());
        var claim = queue.claim();
        assertThat(queue.beginDispatch(claim)).isTrue();
        var execution = students().claim();
        students().append(execution, started());
        succeed(execution);
        var observer = new WorkflowRunQueueStream(queue,runs,
                org.mockito.Mockito.mock(WorkflowRunStopService.class),new ObjectMapper());
        var events = observer.observe(run).collectList().block(java.time.Duration.ofSeconds(5));
        assertThat(events).extracting(org.springframework.http.codec.ServerSentEvent::data)
                .anyMatch(data -> data != null && data.contains("node_started"));
        assertThat(events.get(events.size()-1).data()).contains("workflow_finished");
        assertThat(queue.claim()).isNull();
    }

    @Test
    void dispatchCannotBeRepeatedAfterAnUncertainExecution() {
        var run = enqueue(progress());
        var claim = queue.claim();
        assertThat(queue.beginDispatch(claim)).isTrue();
        var active = students().claim();
        students().unknown(active);
        assertThatThrownBy(() -> succeed(active)).isInstanceOf(StudentRunStore.LeaseLost.class);
        assertThat(queue.beginDispatch(claim)).isFalse();
        assertThat(queue.claim()).isNull();
        assertThat(students().claim()).isNull();
        assertThat(runs.find(run.id(), run.userId(), run.mode()).status()).isEqualTo(WorkflowRun.Status.UNKNOWN);
    }

    @Test
    void freedSlotGoesToTheOldestWaitingRunBeforeANewAdmission() {
        var first = enqueue(progress());
        assertThat(queue.beginDispatch(queue.claim())).isTrue();
        var oldest = enqueue(progress());
        var next = enqueue(progress());
        succeed(students().claim());

        var newcomer = enqueue(progress());

        assertThat(newcomer.status()).isEqualTo(WorkflowRun.Status.QUEUED);
        assertThat(runs.find(oldest.id(), oldest.userId(), oldest.mode()).status()).isEqualTo(WorkflowRun.Status.CLAIMED);
        assertThat(runs.find(next.id(), next.userId(), next.mode()).status()).isEqualTo(WorkflowRun.Status.QUEUED);
        assertThat(queue.claim().runId()).isEqualTo(oldest.id());
        assertThat(countStatus("CLAIMED")).isEqualTo(1);
        assertThat(countStatus("QUEUED")).isEqualTo(2);
    }

    private int countStatus(String status) {
        return jdbc.queryForObject("SELECT count(*) FROM lab_workflow_run WHERE status=?", Integer.class, status);
    }

    private WorkflowRun enqueue(StudentTaskProgress progress) {
        var run = queue.enqueue(progress, new WorkflowRunKey(UUID.randomUUID(), "fingerprint"));
        return runs.freeze(run, new WorkflowRunQueueStore.Payload("workflow",
                WorkflowRunRequest.builder().inputs(Map.of("text", "frozen")).build(),
                new StudentWorkflowEngine.Bindings(Map.of(), Map.of())));
    }

    private StudentRunStore students() {
        return context.getBean(StudentRunStore.class);
    }

    private static StudentRunStore.Event started() {
        var event = new ObjectMapper().createObjectNode().put("event", "node_started");
        event.putObject("data").put("node_id", "start");
        return new StudentRunStore.Event("node_started", "start", "key", event);
    }

    private void succeed(StudentRunStore.Claim claim) {
        var event = new ObjectMapper().createObjectNode().put("event", "workflow_finished");
        event.putObject("data").put("status", "succeeded");
        students().finish(claim, WorkflowRun.Status.SUCCEEDED, event, null);
    }

    @Test
    void concurrentConsumersShareOneDispatchBudget() throws Exception {
        enqueue(progress());
        enqueue(progress());
        var workers = Executors.newFixedThreadPool(8);
        var start = new CountDownLatch(1);
        try {
            var results = java.util.stream.IntStream.range(0, 8).mapToObj(i -> workers.submit(() -> {
                start.await();
                return queue.claim();
            })).toList();
            start.countDown();
            int claimed = 0;
            for (var result : results) if (result.get(10, TimeUnit.SECONDS) != null) claimed++;
            assertThat(claimed).isEqualTo(1);
        } finally { workers.shutdownNow(); }
    }

    @Test
    void studentCannotOccupyAnotherSlotAndQueuedGraphIsFrozen() {
        var student = progress();
        var run = enqueue(student);
        assertThatThrownBy(() -> enqueue(student)).isInstanceOf(BusinessException.class)
                .extracting(error -> ((BusinessException) error).getErrorCode()).isEqualTo("workflow_running");
        jdbc.update("UPDATE student_workflow SET graph_data='{}'::jsonb,graph_revision=2 WHERE id=?", student.getId());
        var claim = queue.claim();
        assertThat(claim.runId()).isEqualTo(run.id());
        assertThat(queue.beginDispatch(claim)).isTrue();
        var frozen = students().claim();
        assertThat(frozen.run().graphRevision()).isEqualTo(1);
        assertThat(frozen.graph()).containsKey("nodes");
        assertThat(frozen.inputs()).containsEntry("text", "frozen");
    }

    @Test
    void relayLimitRollsBackAndCleanupKeepsTheFinalResult() {
        settings.setMaxEventBytesPerRun(1024);
        var run = enqueue(progress());
        var claim = queue.claim();
        assertThat(queue.beginDispatch(claim)).isTrue();
        var worker = students().claim();
        students().append(worker, started());
        var excessive = new StudentRunStore.Event("node_finished", "start", "key",
                new ObjectMapper().createObjectNode().put("body", "x".repeat(1025)));
        assertThatThrownBy(() -> students().append(worker, excessive)).isInstanceOf(StudentRunStore.EventLimit.class);
        assertThat(queue.eventsAfter(run.id(), 0)).hasSize(1);
        succeed(worker);
        jdbc.update("UPDATE lab_workflow_run SET finished_at=CURRENT_TIMESTAMP-INTERVAL '2 hours' WHERE id=?", run.id());
        queue.pruneRelay();
        assertThat(queue.eventsAfter(run.id(), 0)).isEmpty();
        assertThat(runs.find(run.id(), run.userId(), run.mode()).terminalEvent()).contains("workflow_finished");

        var uncertain = enqueue(progress());
        var uncertainClaim = queue.claim();
        assertThat(queue.beginDispatch(uncertainClaim)).isTrue();
        var next = students().claim();
        students().append(next, started());
        students().unknown(next);
        jdbc.update("UPDATE lab_workflow_run SET finished_at=CURRENT_TIMESTAMP-INTERVAL '2 hours' WHERE id=?", uncertain.id());
        queue.pruneRelay();
        assertThat(queue.eventsAfter(uncertain.id(), 0)).isEmpty();
        assertThat(runs.find(uncertain.id(), uncertain.userId(), uncertain.mode()).status()).isEqualTo(WorkflowRun.Status.UNKNOWN);
    }

    @Test
    void incrementalMigrationCanRepeatWithoutChangingHistoricalResults() throws Exception {
        var student = progress();
        var old = enqueue(student);
        assertThat(queue.beginDispatch(queue.claim())).isTrue();
        succeed(students().claim());
        String migration = new ClassPathResource("db/migration/V20261114_add_run_queue.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(migration);
        jdbc.execute(migration);
        var preserved = runs.find(old.id(), old.userId(), old.mode());
        assertThat(preserved.status()).isEqualTo(WorkflowRun.Status.SUCCEEDED);
        assertThat(preserved.graphRevision()).isEqualTo(1);
        assertThat(preserved.terminalEvent()).contains("succeeded");
        assertThat(queue.claim()).isNull();
    }

    private StudentTaskProgress progress() {
        return progress(UUID.randomUUID());
    }

    private StudentTaskProgress progress(UUID taskId) {
        var progress = new StudentTaskProgress();
        progress.setId(UUID.randomUUID());
        progress.setUserId(UUID.randomUUID());
        progress.setTaskId(taskId);
        progress.setTaskVersionId(UUID.randomUUID());
        progress.setMode("experiment");
        progress.setGraphRevision(1L);
        progress.setGraphData("{\"nodes\":[{\"id\":\"start\"}]}");
        jdbc.update("INSERT INTO student_workflow(id,user_id,task_id,mode,graph_data,graph_revision) VALUES(?,?,?,?,?::jsonb,?)",
                progress.getId(), progress.getUserId(), progress.getTaskId(), progress.getMode(), progress.getGraphData(), 1);
        return progress;
    }

    private PGSimpleDataSource source() {
        var source = new PGSimpleDataSource();
        source.setURL(System.getenv("LAB_RUN_TEST_JDBC_URL"));
        source.setUser("postgres");
        source.setPassword(System.getenv("LAB_RUN_TEST_DB_PASSWORD"));
        return source;
    }

    @Configuration
    @EnableTransactionManagement
    static class Transactions {}
}
