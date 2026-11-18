package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.handler.MyUUIDTypeHandler;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.lab.common.console.LabWorkflowExecutionService;
import com.agent.training.lab.common.progress.StudentTaskProgressConverter;
import com.agent.training.lab.common.progress.mapper.StudentTaskProgressMapper;
import com.agent.training.lab.common.progress.service.impl.StudentTaskProgressServiceImpl;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.core.LabServiceImpl;
import com.agent.training.lab.core.WorkflowSubmissionService;
import com.agent.training.lab.core.dto.LabRunRequest;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationStore;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Case;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.CaseReview;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Judgment;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.JudgmentReview;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Status;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationRunner;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationService;
import com.agent.training.lab.core.service.LabWorkflowService;
import com.agent.training.lab.core.validation.TaskConfigValidator;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@EnabledIfEnvironmentVariable(named = "LAB_RUN_TEST_JDBC_URL", matches = ".+")
class WorkflowRunPostgresTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final UUID userId = UUID.randomUUID();
    private final UUID taskId = UUID.randomUUID();
    private final TaskDTO task = new TaskDTO();
    private final Map<String, Object> graph = Map.of("nodes", java.util.List.of(Map.of("id", "start")));
    private final String schema = "lab_run_it_" + UUID.randomUUID().toString().replace("-", "");

    private JdbcTemplate adminJdbc;
    private JdbcTemplate jdbc;
    private AnnotationConfigApplicationContext context;
    private TransactionTemplate tx;
    private StudentTaskProgressServiceImpl progressService;
    private WorkflowRunStore store;
    private WorkflowRunAdmissionService admissionService;
    private LabServiceImpl lab;

    @BeforeEach
    void setUp() throws Exception {
        var database = dataSource();
        adminJdbc = new JdbcTemplate(database);
        adminJdbc.execute("CREATE SCHEMA " + schema);
        var isolated = dataSource();
        isolated.setCurrentSchema(schema);
        jdbc = new JdbcTemplate(isolated);
        applySql("schema.sql");
        applySql("db/migration/V20261111_add_workflow_run.sql");
        applySql("db/migration/V20261112_add_workflow_stop.sql");

        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.getTypeHandlerRegistry().register(MyUUIDTypeHandler.class);
        config.addMapper(StudentTaskProgressMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(isolated);
        factory.setConfiguration(config);
        var session = new SqlSessionTemplate(factory.getObject());

        task.setId(taskId);
        var tasks = mock(TaskClient.class);
        when(tasks.getTaskById(taskId)).thenReturn(task);
        var stepValidator = mock(StandardStepValidator.class);
        when(stepValidator.canRun(any(), eq(task))).thenReturn(true);
        var taskValidator = mock(TaskConfigValidator.class);
        progressService = new StudentTaskProgressServiceImpl();
        ReflectionTestUtils.setField(progressService, "baseMapper", session.getMapper(StudentTaskProgressMapper.class));
        ReflectionTestUtils.setField(progressService, "objectMapper", mapper);
        ReflectionTestUtils.setField(progressService, "protocolReader",
                new com.agent.training.lab.common.step.StandardStepProtocolReader(mapper));
        ReflectionTestUtils.setField(progressService, "taskClient", tasks);

        var transactionManager = new JdbcTransactionManager(isolated);
        tx = new TransactionTemplate(transactionManager);
        context = new AnnotationConfigApplicationContext();
        context.register(TransactionConfiguration.class);
        context.registerBean(PlatformTransactionManager.class, () -> transactionManager);
        context.registerBean(WorkflowRunStore.class, () -> new WorkflowRunStore(jdbc, mapper, 180));
        context.registerBean(WorkflowRunAdmissionService.class, () ->
                new WorkflowRunAdmissionService(context.getBean(WorkflowRunStore.class), progressService,
                        stepValidator, taskValidator, mapper, mock(WorkflowRunQueueStore.class)));
        context.refresh();
        store = context.getBean(WorkflowRunStore.class);
        admissionService = context.getBean(WorkflowRunAdmissionService.class);
        lab = new LabServiceImpl(mock(LabWorkflowService.class), progressService, tasks, taskValidator, stepValidator,
                mapper, new StudentTaskProgressConverter(), mock(GraphSnapshotRunClient.class),
                store, mock(LabWorkflowExecutionService.class), mock(WorkflowRunStopService.class),
                new MeetingNotesEvaluationStore(jdbc, mapper));
    }

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
        if (adminJdbc != null) {
            adminJdbc.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    @Test
    void taskVersionIsFrozenInBothRunModesAndChangingOnlyTemplateRequiresReset() {
        UUID firstVersion = UUID.randomUUID();
        task.setPublishedVersionId(firstVersion);
        for (String mode : java.util.List.of("standard", "experiment")) {
            var first = admissionService.admit(userId, taskId, mode, task, graph,
                    new WorkflowRunKey(UUID.randomUUID(), "version-one"));
            assertThat(first.run().taskVersionId()).isEqualTo(firstVersion);
            var progress = progressService.get(userId, taskId, mode);
            assertThat(new StudentTaskProgressConverter().toLabStateDTO(progress).getTaskVersionId())
                    .isEqualTo(firstVersion);
            task.setPublishedVersionId(UUID.randomUUID());
            assertThatThrownBy(() -> admissionService.admit(userId, taskId, mode, task, graph,
                    new WorkflowRunKey(UUID.randomUUID(), "version-two"))).hasMessageContaining("重置");
            assertThat(progressService.get(userId, taskId, mode).getTaskVersionId()).isEqualTo(firstVersion);
            progressService.resetForStandard(userId, taskId, task, mode);
            var next = admissionService.admit(userId, taskId, mode, task, graph,
                    new WorkflowRunKey(UUID.randomUUID(), "version-two"));
            assertThat(next.run().taskVersionId()).isEqualTo(task.getPublishedVersionId());
            assertThat(store.find(first.run().id(), userId, mode).taskVersionId()).isEqualTo(firstVersion);
            task.setPublishedVersionId(firstVersion);
        }
    }

    @Test
    void changingProtocolRequiresResetBeforeNewAdmissionWithoutDestroyingOldProgress() {
        task.setStandardStepProtocol(Map.of("version", "v1", "steps", java.util.List.of(
                Map.of("stepId", "step-1", "title", "旧规则"))));
        var validator = new StandardStepValidator(progressService, mapper,
                new com.agent.training.lab.common.step.StandardStepProtocolReader(mapper));
        var original = progressService.getOrCreate(userId, taskId, task, "standard");
        validator.completeCurrentStep(original, task, validator.parseProtocol(task, taskId).getSteps().get(0));
        var completed = progressService.get(userId, taskId, "standard");
        assertThat(validator.canRun(completed, task)).isTrue();

        task.setStandardStepProtocol(Map.of("version", "v1", "steps", java.util.List.of(
                Map.of("stepId", "step-1", "title", "新规则"))));
        var guarded = new WorkflowRunAdmissionService(store, progressService, validator, new TaskConfigValidator(), mapper, mock(WorkflowRunQueueStore.class));
        assertThatThrownBy(() -> tx.execute(status -> guarded.admit(userId, taskId, "standard", task, graph,
                new WorkflowRunKey(UUID.randomUUID(), "new-protocol"))))
                .isInstanceOf(com.agent.training.common.exception.BusinessException.class).hasMessageContaining("重置");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_workflow_run", Long.class)).isZero();
        assertThat(progressService.get(userId, taskId, "standard").getProtocolVersion()).isEqualTo(original.getProtocolVersion());

        progressService.resetForStandard(userId, taskId, task, "standard");
        var reset = progressService.get(userId, taskId, "standard");
        assertThat(reset.getProtocolVersion()).isNotEqualTo(original.getProtocolVersion());
        assertThat(validator.canRun(reset, task)).isFalse();
        validator.completeCurrentStep(reset, task, validator.parseProtocol(task, taskId).getSteps().get(0));
        var result = tx.execute(status -> guarded.admit(userId, taskId, "standard", task, graph,
                new WorkflowRunKey(UUID.randomUUID(), "after-reset")));
        assertThat(result.created()).isTrue();
    }

    @Test
    void concurrentRetryCreatesOneRunAndCannotReplaceTheSavedGraph() throws Exception {
        var key = new WorkflowRunKey(UUID.randomUUID(), "same-request");
        var start = new CountDownLatch(1);
        var threads = Executors.newFixedThreadPool(2);
        try {
            var first = threads.submit(() -> {
                start.await();
                return admit(graph, key);
            });
            var second = threads.submit(() -> {
                start.await();
                return admit(graph, key);
            });
            start.countDown();
            var a = first.get(10, TimeUnit.SECONDS);
            var b = second.get(10, TimeUnit.SECONDS);
            assertThat(a.created()).isNotEqualTo(b.created());
            assertThat(a.run().id()).isEqualTo(b.run().id());
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_workflow_run", Long.class)).isEqualTo(1);

            var newerGraph = Map.<String, Object>of("nodes", java.util.List.of(Map.of("id", "revised")));
            admit(newerGraph, new WorkflowRunKey(UUID.randomUUID(), "newer"));
            assertThat(admit(graph, key).created()).isFalse();
            assertThat(progressService.get(userId, taskId, "standard").getGraphData()).contains("revised");
            assertCode(() -> admit(graph, new WorkflowRunKey(key.requestId(), "different-input")), "run_request_conflict");
        } finally {
            threads.shutdownNow();
        }
    }

    @Test
    void failedAuditCanRetryAndLateDeliveryDoesNotRewindThePointer() throws Exception {
        var older = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "older")).run();
        var newer = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "newer")).run();
        finish(older, WorkflowRun.Status.SUCCEEDED);
        finish(newer, WorkflowRun.Status.SUCCEEDED);

        var execution = mock(ExecutionClient.class);
        when(execution.saveTrace(any(ExecutionTraceDTO.class)))
                .thenThrow(new IllegalStateException("response lost"))
                .thenAnswer(invocation -> invocation.getArgument(0));
        var publisher = new WorkflowRunAuditPublisher(store, execution, mapper,
                com.agent.training.execution.dto.RunAuditNotice.Transport.FEIGN, java.util.Optional.empty());

        publisher.deliverNow(newer.id());
        assertThat(store.find(newer.id(), userId, "standard").auditDelivered()).isFalse();
        assertThat(progressService.get(userId, taskId, "standard").getLastRunId()).isNull();
        assertThat(store.claimAudit(newer.id())).isNull();

        makeAuditDue(newer.id());
        publisher.deliverNow(newer.id());
        publisher.deliverNow(older.id());

        assertThat(store.find(older.id(), userId, "standard").auditDelivered()).isTrue();
        assertThat(store.find(newer.id(), userId, "standard").auditDelivered()).isTrue();
        assertThat(progressService.get(userId, taskId, "standard").getLastRunId()).isEqualTo(newer.id().toString());
    }

    @Test
    void aReclaimedAuditRejectsOldConfirmationAndCannotRestoreResetPointer() {
        var run = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "run")).run();
        finish(run, WorkflowRun.Status.SUCCEEDED);
        var oldClaim = store.claimAudit(run.id());
        makeAuditDue(run.id());
        var currentClaim = store.claimAudit(run.id());
        store.acknowledgeAudit(oldClaim);
        assertThat(store.find(run.id(), userId, "standard").auditDelivered()).isFalse();

        progressService.resetForStandard(userId, taskId, task, "standard");
        store.acknowledgeAudit(currentClaim);
        var progress = progressService.get(userId, taskId, "standard");
        assertThat(progress.getGraphRevision()).isGreaterThan(run.graphRevision());
        assertThat(progress.getLastRunId()).isNull();
        assertThat(store.find(run.id(), userId, "standard").auditDelivered()).isTrue();
    }

    @Test
    void rabbitReplayIsBoundedAndLatePersistenceReceiptsCannotRewindProgress() {
        var older = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "rabbit-old")).run();
        var newer = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "rabbit-new")).run();
        finish(older, WorkflowRun.Status.SUCCEEDED);
        finish(newer, WorkflowRun.Status.SUCCEEDED);
        var first = store.claimAudit(older.id());
        assertThat(store.replayAudit(older.id())).isFalse();
        store.retryAudit(first, 1);
        assertThat(store.claimAudit(older.id())).isNull();
        assertThat(store.readAudit(older.id()).trace().getId()).isEqualTo(older.id());
        assertThat(store.replayAudit(older.id())).isTrue();
        var replay = store.claimAudit(older.id());
        store.markAuditPublished(replay);
        assertThat(store.claimAudit(older.id())).isNull();
        assertThat(store.readAudit(older.id()).delivered()).isFalse();
        store.acknowledgePersisted(newer.id());
        store.acknowledgePersisted(older.id());
        store.acknowledgePersisted(older.id());
        assertThat(store.replayAudit(older.id())).isFalse();
        assertThat(store.readAudit(older.id()).trace()).isNull();
        assertThat(progressService.get(userId, taskId, "standard").getLastRunId()).isEqualTo(newer.id().toString());
    }

    @Test
    void submissionBindsCurrentRevisionAndSuccessfulRunEvenWhileAuditIsPending() {
        var success = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "success")).run();
        finish(success, WorkflowRun.Status.SUCCEEDED);

        var changedGraph = Map.<String, Object>of("nodes", java.util.List.of(Map.of("id", "changed")));
        assertCode(() -> submit(changedGraph), "submission_graph_changed");
        progressService.saveGraph(success.progressId(), "{\"nodes\":[{\"id\":\"changed\"}]}");
        assertCode(() -> submit(changedGraph), "submission_requires_success");

        var failed = admit(changedGraph, new WorkflowRunKey(UUID.randomUUID(), "failed")).run();
        finish(failed, WorkflowRun.Status.FAILED);
        assertCode(() -> submit(changedGraph), "submission_requires_success");

        var completed = admit(changedGraph, new WorkflowRunKey(UUID.randomUUID(), "completed")).run();
        finish(completed, WorkflowRun.Status.SUCCEEDED);
        submit(changedGraph);
        submit(changedGraph);
        var progress = progressService.get(userId, taskId, "standard");
        assertThat(progress.getStatus()).isEqualTo("SUBMITTED");
        assertThat(progress.getSubmittedRunId()).isEqualTo(completed.id());
        assertThat(progress.getGraphRevision()).isEqualTo(completed.graphRevision());
        assertThat(store.find(completed.id(), userId, "standard").auditDelivered()).isFalse();
    }

    @Test
    void gradingIsQueuedOnlyForTheActualSubmissionAndExpiresWithoutRedispatch() {
        task.setMeetingNotesGradingEnabled(true);
        var completed = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "submission")).run();
        finish(completed, WorkflowRun.Status.SUCCEEDED);

        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.claim() == null))).isTrue();
        submit(graph);
        submit(graph);
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(submission -> assertThat(submission.evaluationStatus()).isEqualTo("PENDING"));

        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.claim() != null))).isTrue();
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.claim() == null))).isTrue();
        jdbc.update("UPDATE lab_workflow_evaluation SET claim_until=CURRENT_TIMESTAMP WHERE submitted_run_id=?",
                completed.id());
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.claim() == null))).isTrue();
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(submission -> assertThat(submission.evaluationStatus()).isEqualTo("REVIEW_REQUIRED"));
    }

    @Test
    void knowledgeGradingContinuesAfterProvisionalCaseAndPreservesDefinitiveFailure() {
        task.setKnowledgeQaGradingEnabled(true);
        var completed = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "knowledge submission")).run();
        finish(completed, WorkflowRun.Status.SUCCEEDED);
        submit(graph);

        assertThat(jdbc.queryForObject("SELECT evaluation_type FROM lab_workflow_evaluation WHERE submitted_run_id=?",
                String.class, completed.id())).isEqualTo("KNOWLEDGE_QA");
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        var pending = new MeetingNotesEvaluation.Case("语义待复核", MeetingNotesEvaluation.Status.REVIEW_REQUIRED,
                Map.of(), "学生答案", java.util.List.of(), null);
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.finishCase(evaluations.claim(), pending, 2)))).isTrue();
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(submission -> assertThat(submission.evaluationStatus()).isEqualTo("PENDING"));

        var invalid = new MeetingNotesEvaluation.Case("引用无证据", MeetingNotesEvaluation.Status.FAILED,
                Map.of(), "伪造引用", java.util.List.of(), null);
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.finishCase(evaluations.claim(), invalid, 2)))).isTrue();
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(submission -> assertThat(submission.evaluationStatus()).isEqualTo("FAILED"));
        assertThat(evaluations.reviewKnowledgeQa(completed.id(), UUID.randomUUID(),
                MeetingNotesEvaluation.Status.PASSED, "尝试覆盖失败", List.of(), evaluationCases(completed.id()))).isFalse();
    }

    @Test
    void singleCaseRetryPreservesOtherEvidenceAndRejectsStaleReview() throws Exception {
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        UUID submission = createReviewableKnowledgeEvaluation(evaluations);
        String beforeRetry = evaluationCases(submission);
        jdbc.execute("ALTER TABLE lab_workflow_evaluation DROP COLUMN retry_case_index");
        String migration = "db/migration/V20261121_knowledge_qa_case_retry.sql";
        applySql(migration);
        applySql(migration);
        assertThat(evaluationCases(submission)).isEqualTo(beforeRetry);

        assertThat(evaluations.retryKnowledgeQaCase(submission, -1, beforeRetry)).isFalse();
        assertThat(evaluations.retryKnowledgeQaCase(submission, 2, beforeRetry)).isFalse();
        assertThat(evaluations.retryKnowledgeQaCase(submission, 1, "[]")).isFalse();
        assertThat(evaluations.retryKnowledgeQaCase(submission, 1, beforeRetry)).isTrue();
        assertThat(evaluations.retryKnowledgeQaCase(submission, 0, beforeRetry)).isFalse();
        assertThat(evaluationCases(submission)).isEqualTo(beforeRetry);
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(item -> assertThat(item.evaluationStatus()).isEqualTo("PENDING"));

        tx.executeWithoutResult(status -> evaluations.delay(evaluations.claim()));
        assertThat(jdbc.queryForObject("SELECT retry_case_index FROM lab_workflow_evaluation WHERE submitted_run_id=?",
                Integer.class, submission)).isEqualTo(1);
        jdbc.update("UPDATE lab_workflow_evaluation SET available_at=CURRENT_TIMESTAMP WHERE submitted_run_id=?", submission);

        var newCase = evaluationCase("第二条", MeetingNotesEvaluation.Status.PASSED, "重新取得的回答", null);
        assertThat(Boolean.TRUE.equals(tx.execute(status ->
                evaluations.finishCase(evaluations.claim(), newCase, 2)))).isTrue();
        var changed = mapper.readTree(evaluationCases(submission));
        assertThat(changed.size()).isEqualTo(2);
        assertThat(changed.get(0)).isEqualTo(mapper.readTree(beforeRetry).get(0));
        assertThat(changed.get(1).path("output").asText()).isEqualTo(newCase.output());
        assertThat(jdbc.queryForObject("SELECT total_cases FROM lab_workflow_evaluation WHERE submitted_run_id=?",
                Integer.class, submission)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT reason FROM lab_workflow_evaluation WHERE submitted_run_id=?",
                String.class, submission)).isEqualTo("第一条判题原因");
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(item -> assertThat(item.evaluationStatus()).isEqualTo("REVIEW_REQUIRED"));
        assertThat(evaluations.reviewKnowledgeQa(submission, UUID.randomUUID(), MeetingNotesEvaluation.Status.FAILED,
                "基于旧证据的复核", List.of(), beforeRetry)).isFalse();
    }

    @Test
    void failedOrExpiredCaseRetryLeavesEvidenceAndClearsItsClaim() {
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        UUID submission = createReviewableKnowledgeEvaluation(evaluations);
        String beforeRetry = evaluationCases(submission);
        assertThat(evaluations.retryKnowledgeQaCase(submission, 1, beforeRetry)).isTrue();
        var conflicting = evaluationCase("第二条", MeetingNotesEvaluation.Status.FAILED, "失败的新回答", null);
        tx.executeWithoutResult(status -> {
            var expired = evaluations.claim();
            jdbc.update("UPDATE lab_workflow_evaluation SET claim_until=CURRENT_TIMESTAMP WHERE submitted_run_id=?", submission);
            assertThat(evaluations.claim() == null).isTrue();
            assertThat(evaluations.finishCase(expired, conflicting, 2)).isFalse();
        });
        assertThat(evaluationCases(submission)).isEqualTo(beforeRetry);
        assertThat(evaluations.retryKnowledgeQaCase(submission, 1, beforeRetry)).isTrue();
        tx.executeWithoutResult(status -> evaluations.finish(evaluations.claim(),
                MeetingNotesEvaluation.Status.REVIEW_REQUIRED, "重判运行暂时不可用"));
        assertThat(evaluationCases(submission)).isEqualTo(beforeRetry);
        assertThat(evaluations.retryKnowledgeQaCase(submission, 1, beforeRetry)).isTrue();
        assertThat(Boolean.TRUE.equals(tx.execute(status ->
                evaluations.finishCase(evaluations.claim(), conflicting, 2)))).isTrue();
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(item -> assertThat(item.evaluationStatus()).isEqualTo("FAILED"));
        assertThat(jdbc.queryForObject("SELECT retry_case_index FROM lab_workflow_evaluation WHERE submitted_run_id=?",
                Integer.class, submission)).isNull();
    }

    private UUID createReviewableKnowledgeEvaluation(MeetingNotesEvaluationStore evaluations) {
        task.setKnowledgeQaGradingEnabled(true);
        var run = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "retry knowledge submission")).run();
        finish(run, WorkflowRun.Status.SUCCEEDED);
        submit(graph);
        var first = evaluationCase("第一条", MeetingNotesEvaluation.Status.REVIEW_REQUIRED, "原始回答一", "第一条判题原因");
        var second = evaluationCase("第二条", MeetingNotesEvaluation.Status.REVIEW_REQUIRED, "原始回答二", "第二条判题原因");
        assertThat(Boolean.TRUE.equals(tx.execute(status ->
                evaluations.finishCase(evaluations.claim(), first, 2)))).isTrue();
        assertThat(Boolean.TRUE.equals(tx.execute(status ->
                evaluations.finishCase(evaluations.claim(), second, 2)))).isTrue();
        return run.id();
    }

    @Test
    void competingReviewsPersistOnlyOneTeachersVerdictReasonsAndFeedback() throws Exception {
        task.setGenericGradingEnabled(true);
        var run = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "review race")).run();
        finish(run, WorkflowRun.Status.SUCCEEDED);
        submit(graph);
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        var original = List.of(new Judgment("time", Status.PASSED, "时间有条件", "核验后", null),
                new Judgment("desk", Status.PASSED, "可到服务台", "服务台", null));
        var pending = new Case("认领流程", Status.REVIEW_REQUIRED, Map.of(), "服务台核验后", List.of(), null,
                List.of(), original, true, null, null, null);
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.finishCase(evaluations.claim(), pending, 1)))).isTrue();
        var service = new MeetingNotesEvaluationService(evaluations, store, progressService,
                mock(TaskClient.class), mock(MeetingNotesEvaluationRunner.class));
        record Ballot(UUID teacher, boolean passed, String note, String feedback, List<JudgmentReview> items) {}
        var ballots = List.of(new Ballot(UUID.randomUUID(), false, "甲的整卷意见", "补充办理条件",
                        List.of(new JudgmentReview("time", false, "时限缺依据"), new JudgmentReview("desk", false, "未说明核验人"))),
                new Ballot(UUID.randomUUID(), true, "乙的整卷意见", "流程清晰",
                        List.of(new JudgmentReview("time", true, null), new JudgmentReview("desk", true, null))));
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var threads = Executors.newFixedThreadPool(2);
        try {
            var writes = ballots.stream().map(ballot -> threads.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    service.review(run.id(), ballot.teacher(), ballot.passed(), ballot.note(),
                            List.of(new CaseReview(0, ballot.items())), ballot.feedback());
                    return true;
                } catch (BusinessException rejected) {
                    assertThat(rejected.getErrorCode()).isEqualTo("evaluation_review_conflict");
                    return false;
                }
            })).toList();
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var first = writes.get(0).get(10, TimeUnit.SECONDS);
            assertThat(writes.get(1).get(10, TimeUnit.SECONDS)).isNotEqualTo(first);
            var winner = ballots.get(first ? 0 : 1);
            var saved = service.teacher(run.id());
            assertThat(saved.reviewerId()).isEqualTo(winner.teacher());
            assertThat(saved.reviewReason()).isEqualTo(winner.note());
            assertThat(saved.status()).isEqualTo(winner.passed() ? Status.PASSED : Status.FAILED);
            assertThat(saved.cases().get(0).judgments()).zipSatisfy(winner.items(), (item, decision) -> {
                assertThat(item.status()).isEqualTo(Status.PASSED);
                assertThat(item.code()).isEqualTo(decision.code());
                assertThat(item.confirmedStatus()).isEqualTo(saved.status());
                assertThat(item.overrideReason()).isEqualTo(decision.overrideReason());
            });
            assertThat(service.student(userId, taskId).studentFeedback()).isEqualTo(winner.feedback());
        } finally {
            start.countDown();
            threads.shutdownNow();
        }
    }

    private String evaluationCases(UUID submission) {
        return jdbc.queryForObject("SELECT case_results::text FROM lab_workflow_evaluation WHERE submitted_run_id=?",
                String.class, submission);
    }

    private MeetingNotesEvaluation.Case evaluationCase(String name, MeetingNotesEvaluation.Status status,
                                                       String output, String reason) {
        return new MeetingNotesEvaluation.Case(name, status, Map.of(), output, List.of(), reason);
    }

    @Test
    void submittedRunStillUsesItsFrozenEvidenceAfterRerunResetAndAuditDelivery() {
        var submittedGraph = Map.<String, Object>of("nodes", java.util.List.of(Map.of("id", "minutes")),
                "environment_variables", java.util.List.of(Map.of("name", "token", "value_type", "secret", "value", "private")),
                "workflow", Map.of("environment_variables",
                        java.util.List.of(Map.of("name", "legacy", "type", "secret", "value", "private"))));
        var submitted = admit(submittedGraph, new WorkflowRunKey(UUID.randomUUID(), "submitted")).run();
        var trace = traceFor(submitted, WorkflowRun.Status.SUCCEEDED);
        trace.setInputs(Map.of("meeting", "first"));
        trace.setOutputs(Map.of("summary", "first summary"));
        trace.setParsedLogs(Map.of("steps", java.util.List.of(Map.of("event", "node_finished", "node_id", "minutes"))));
        store.recordTerminal(submitted.id(), WorkflowRun.Status.SUCCEEDED,
                "{\"event\":\"workflow_finished\",\"data\":{\"outputs\":{\"summary\":\"first summary\"}}}", trace);
        submit(submittedGraph);

        var execution = mock(ExecutionClient.class);
        var submissions = new WorkflowSubmissionService(store, execution, mapper);
        var pending = submissions.get(submitted.id());
        assertThat(pending.graphData().at("/nodes/0/id").asText()).isEqualTo("minutes");
        assertThat(pending.graphData().at("/environment_variables/0/name").asText()).isEqualTo("token");
        assertThat(pending.graphData().at("/environment_variables/0/value").isMissingNode()).isTrue();
        assertThat(pending.graphData().at("/workflow/environment_variables/0/value").isMissingNode()).isTrue();
        assertThat(pending.trace()).isEqualTo(trace);
        assertThat(pending.auditDelivered()).isFalse();
        verifyNoInteractions(execution);

        var changedGraph = Map.<String, Object>of("nodes", java.util.List.of(Map.of("id", "later")));
        var trial = admit(changedGraph, new WorkflowRunKey(UUID.randomUUID(), "trial")).run();
        finish(trial, WorkflowRun.Status.SUCCEEDED);
        store.acknowledgeAudit(store.claimAudit(trial.id()));
        assertThat(progressService.get(userId, taskId, "standard").getLastRunId()).isEqualTo(trial.id().toString());
        assertCode(() -> submissions.get(trial.id()), "submission_not_found");

        progressService.resetForStandard(userId, taskId, task, "standard");
        var reset = progressService.get(userId, taskId, "standard");
        assertThat(reset.getSubmittedRunId()).isNull();
        assertThat(reset.getLastRunId()).isNull();
        assertThat(submissions.list(taskId, userId)).extracting(WorkflowRunStore.Submission::submittedRunId)
                .containsExactly(submitted.id());
        assertThat(submissions.list(taskId, UUID.randomUUID())).isEmpty();
        assertThat(submissions.get(submitted.id())).isEqualTo(pending);

        store.acknowledgeAudit(store.claimAudit(submitted.id()));
        when(execution.getTrace(submitted.id())).thenReturn(trace);
        var delivered = submissions.get(submitted.id());
        assertThat(delivered.auditDelivered()).isTrue();
        assertThat(delivered.graphData()).isEqualTo(pending.graphData());
        assertThat(delivered.trace()).isEqualTo(pending.trace());
        assertThat(delivered.submittedAt()).isEqualTo(pending.submittedAt());

        // 伪造或串线的执行服务响应不能变成该交卷的输入、输出或节点轨迹。
        when(execution.getTrace(submitted.id())).thenReturn(traceFor(trial, WorkflowRun.Status.SUCCEEDED));
        assertThat(submissions.get(submitted.id()).trace()).isNull();
        assertThat(submissions.get(submitted.id()).terminalOutputs().path("summary").asText())
                .isEqualTo("first summary");
    }

    @Test
    void previousSubmissionSkipsTrialsAndOtherStudentsEvenWhenSubmissionTimesMatch() {
        var first = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "first")).run();
        finish(first, WorkflowRun.Status.SUCCEEDED);
        submit(graph);
        progressService.resetForStandard(userId, taskId, task, "standard");

        UUID peer = UUID.randomUUID();
        var other = admissionService.admit(peer, taskId, "standard", task, graph,
                new WorkflowRunKey(UUID.randomUUID(), "peer")).run();
        finish(other, WorkflowRun.Status.SUCCEEDED);
        tx.executeWithoutResult(status -> lab.submitTask(peer, taskId, "standard", graph));
        var trial = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "trial")).run();
        finish(trial, WorkflowRun.Status.SUCCEEDED);
        var latest = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "latest")).run();
        finish(latest, WorkflowRun.Status.SUCCEEDED);
        submit(graph);

        jdbc.update("UPDATE lab_workflow_submission SET submitted_at = CURRENT_TIMESTAMP");
        var current = store.listSubmissions(taskId, userId).get(0);
        assertThat(current.submittedRunId()).isEqualTo(latest.id());
        assertThat(store.previousSubmissionId(current)).isEqualTo(first.id());
        assertThat(store.previousSubmissionId(store.findSubmission(first.id()).submission())).isNull();
        assertThat(store.previousSubmissionId(store.findSubmission(other.id()).submission())).isNull();
    }

    @Test
    void submissionMigrationBackfillsOnlyTheExistingPointerAndPreservesItAfterReset() throws Exception {
        var older = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "older")).run();
        finish(older, WorkflowRun.Status.SUCCEEDED);
        var submitted = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "submitted")).run();
        finish(submitted, WorkflowRun.Status.SUCCEEDED);
        var progress = progressService.get(userId, taskId, "standard");
        progressService.markSubmitted(progress, submitted.id());
        jdbc.execute("DROP TABLE lab_workflow_evaluation");
        jdbc.execute("DROP TABLE lab_workflow_submission");

        String migration = "db/migration/V20261118_preserve_workflow_submissions.sql";
        applySql(migration);
        applySql("db/migration/V20261119_meeting_notes_evaluation.sql");
        var historic = store.listSubmissions(taskId, userId);
        assertThat(historic).extracting(WorkflowRunStore.Submission::submittedRunId).containsExactly(submitted.id());
        assertThat(store.findSubmission(older.id())).isNull();
        progressService.resetForStandard(userId, taskId, task, "standard");
        applySql(migration);
        assertThat(store.listSubmissions(taskId, userId)).isEqualTo(historic);
    }

    @Test
    void expiredRunStaysUnknownOnRetryWithoutSchedulingAnotherExecution() {
        var key = new WorkflowRunKey(UUID.randomUUID(), "same-request");
        var run = admit(graph, key).run();
        jdbc.update("UPDATE lab_workflow_run SET reconcile_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE id = ?", run.id());

        assertThat(store.markExpiredRunsUnknown()).isEqualTo(1);
        var retry = admit(graph, key);
        assertThat(retry.created()).isFalse();
        assertThat(retry.run().id()).isEqualTo(run.id());
        assertThat(retry.run().status()).isEqualTo(WorkflowRun.Status.UNKNOWN);
        assertThat(store.claimAudit(run.id())).isNull();
    }

    @Test
    void stopIntentRetriesBeforeEngineStartsAndNeverOverwritesTerminal() {
        var run = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "stop-request")).run();
        var client = mock(GraphSnapshotRunClient.class);
        var stops = new WorkflowRunStopService(store, client);
        when(client.stop(userId, taskId, run.id().toString())).thenReturn(false, true);
        assertCode(() -> stops.request(UUID.randomUUID(), run.id(), "standard"), "run_not_found");
        var pending = stops.request(userId, run.id(), "standard");
        assertThat(pending.status()).isEqualTo(WorkflowRun.Status.RUNNING);
        assertThat(pending.stopRequested()).isTrue();
        assertThat(pending.stopCommandAccepted()).isFalse();
        assertThat(store.claimStop(run.id())).isNull();
        jdbc.update("UPDATE lab_workflow_run SET stop_next_at=CURRENT_TIMESTAMP WHERE id=?", run.id());
        stops.retryPending();
        assertThat(store.find(run.id(), userId, "standard").stopCommandAccepted()).isTrue();
        // 停止请求和成功可能竞态，实际成功不会被命令回执覆盖。
        finish(run, WorkflowRun.Status.SUCCEEDED);
        var completed = stops.request(userId, run.id(), "standard");
        assertThat(completed.status()).isEqualTo(WorkflowRun.Status.SUCCEEDED);
        assertThat(store.claimStop(run.id())).isNull();
    }

    @Test
    void fingerprintIgnoresObjectOrderButIncludesRunInputs() {
        var request = new LabRunRequest();
        request.setRequestId(UUID.randomUUID());
        var inputs = new LinkedHashMap<String, Object>();
        inputs.put("b", 1);
        inputs.put("a", 2);
        request.setInputs(inputs);
        var first = WorkflowRunKey.from(request, "workflow-stream", mapper);

        request.setInputs(Map.of("a", 2, "b", 1));
        assertThat(WorkflowRunKey.from(request, "workflow-stream", mapper)).isEqualTo(first);
        request.setInputs(Map.of("a", 2, "b", 3));
        assertThat(WorkflowRunKey.from(request, "workflow-stream", mapper).fingerprint()).isNotEqualTo(first.fingerprint());
    }

    private WorkflowRun.Admission admit(Map<String, Object> currentGraph, WorkflowRunKey key) {
        return admissionService.admit(userId, taskId, "standard", task, currentGraph, key);
    }

    private void submit(Map<String, Object> currentGraph) {
        tx.executeWithoutResult(status -> lab.submitTask(userId, taskId, "standard", currentGraph));
    }

    private void finish(WorkflowRun run, WorkflowRun.Status status) {
        store.recordTerminal(run.id(), status, "{\"event\":\"workflow_finished\"}", traceFor(run, status));
    }

    private ExecutionTraceDTO traceFor(WorkflowRun run, WorkflowRun.Status status) {
        var trace = new ExecutionTraceDTO();
        trace.setId(run.id());
        trace.setUserId(run.userId());
        trace.setTaskId(run.taskId());
        trace.setTaskVersionId(run.taskVersionId());
        trace.setWorkflowId(run.progressId());
        trace.setExecutionMode(run.executionMode());
        trace.setStatus(status.name());
        return trace;
    }

    private void makeAuditDue(UUID runId) {
        jdbc.update("UPDATE lab_workflow_run SET audit_next_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE id = ?", runId);
    }

    private void applySql(String path) throws Exception {
        var sql = new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(sql);
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }

    private static PGSimpleDataSource dataSource() {
        var dataSource = new PGSimpleDataSource();
        dataSource.setURL(System.getenv("LAB_RUN_TEST_JDBC_URL"));
        dataSource.setUser("postgres");
        dataSource.setPassword(System.getenv("LAB_RUN_TEST_DB_PASSWORD"));
        return dataSource;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class TransactionConfiguration {}
}
