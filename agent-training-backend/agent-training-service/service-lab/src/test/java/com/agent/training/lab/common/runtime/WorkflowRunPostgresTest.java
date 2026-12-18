package com.agent.training.lab.common.runtime;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.handler.MyUUIDTypeHandler;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.lab.common.runtime.student.StudentRunStore;
import com.agent.training.lab.common.runtime.student.StudentRunWorker;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.agent.training.lab.core.service.impl.LabWorkflowServiceImpl;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Kind;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Status;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationRunner;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationService;
import com.agent.training.lab.core.service.LabWorkflowService;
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
    private final WorkflowRunQueueProperties settings = new WorkflowRunQueueProperties();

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
        task.setPublishedVersionId(UUID.randomUUID());
        task.setWorkflowMode("workflow");
        var tasks = mock(TaskClient.class);
        when(tasks.getTaskById(taskId)).thenReturn(task);
        var stepValidator = mock(StandardStepValidator.class);
        when(stepValidator.canRun(any(), eq(task))).thenReturn(true);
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
        context.registerBean(WorkflowRunQueueStore.class, () ->
                new WorkflowRunQueueStore(jdbc, context.getBean(WorkflowRunStore.class), settings));
        context.registerBean(StudentRunStore.class, () ->
                new StudentRunStore(jdbc, mapper, context.getBean(WorkflowRunStore.class), settings));
        context.registerBean(WorkflowRunAdmissionService.class, () ->
                new WorkflowRunAdmissionService(context.getBean(WorkflowRunStore.class), progressService,
                        stepValidator, mapper, context.getBean(WorkflowRunQueueStore.class)));
        context.refresh();
        store = context.getBean(WorkflowRunStore.class);
        admissionService = context.getBean(WorkflowRunAdmissionService.class);
        lab = new LabServiceImpl(mock(LabWorkflowService.class), progressService, tasks, stepValidator,
                mapper, new StudentTaskProgressConverter(),
                store, mock(LabWorkflowExecutionService.class), mock(WorkflowRunStopService.class),
                new MeetingNotesEvaluationStore(jdbc, mapper), mock(NodeCapabilities.class));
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
                    new WorkflowRunKey(UUID.randomUUID(), "version-one"), payload());
            finish(first.run(), WorkflowRun.Status.SUCCEEDED);
            assertThat(first.run().taskVersionId()).isEqualTo(firstVersion);
            var progress = progressService.get(userId, taskId, mode);
            assertThat(new StudentTaskProgressConverter().toLabStateDTO(progress).getTaskVersionId())
                    .isEqualTo(firstVersion);
            task.setPublishedVersionId(UUID.randomUUID());
            assertThatThrownBy(() -> admissionService.admit(userId, taskId, mode, task, graph,
                    new WorkflowRunKey(UUID.randomUUID(), "version-two"), payload())).hasMessageContaining("重置");
            assertThat(progressService.get(userId, taskId, mode).getTaskVersionId()).isEqualTo(firstVersion);
            progressService.resetForStandard(userId, taskId, task, mode);
            var next = admissionService.admit(userId, taskId, mode, task, graph,
                    new WorkflowRunKey(UUID.randomUUID(), "version-two"), payload());
            assertThat(next.run().taskVersionId()).isEqualTo(task.getPublishedVersionId());
            assertThat(store.find(first.run().id(), userId, mode).taskVersionId()).isEqualTo(firstVersion);
            finish(next.run(), WorkflowRun.Status.SUCCEEDED);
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
        var guarded = new WorkflowRunAdmissionService(store, progressService, validator, mapper, mock(WorkflowRunQueueStore.class));
        assertThatThrownBy(() -> tx.execute(status -> guarded.admit(userId, taskId, "standard", task, graph,
                new WorkflowRunKey(UUID.randomUUID(), "new-protocol"), payload())))
                .isInstanceOf(com.agent.training.common.exception.BusinessException.class).hasMessageContaining("重置");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_workflow_run", Long.class)).isZero();
        assertThat(progressService.get(userId, taskId, "standard").getProtocolVersion()).isEqualTo(original.getProtocolVersion());

        progressService.resetForStandard(userId, taskId, task, "standard");
        var reset = progressService.get(userId, taskId, "standard");
        assertThat(reset.getProtocolVersion()).isNotEqualTo(original.getProtocolVersion());
        assertThat(validator.canRun(reset, task)).isFalse();
        validator.completeCurrentStep(reset, task, validator.parseProtocol(task, taskId).getSteps().get(0));
        var result = tx.execute(status -> guarded.admit(userId, taskId, "standard", task, graph,
                new WorkflowRunKey(UUID.randomUUID(), "after-reset"), payload()));
        assertThat(result.created()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"false,experiment", "true,standard"})
    void javaRunUsesOneCoordinatorFromAdmissionToReplay(boolean queued, String mode) throws Exception {
        settings.setEnabled(queued);
        task.setPublishedVersionId(UUID.randomUUID());
        task.setWorkflowMode("workflow");
        var tasks = mock(TaskClient.class);
        when(tasks.getTaskById(taskId)).thenReturn(task);
        var queue = context.getBean(WorkflowRunQueueStore.class);
        var stop = new WorkflowRunStopService(store);
        var relay = new WorkflowRunQueueStream(queue, store, stop, mapper);
        var execution = new LabWorkflowExecutionService(mock(WorkflowRunAuditPublisher.class), mapper, relay);
        var models = mock(PlatformModelClient.class);
        when(models.resolveChat("p", "m")).thenReturn(new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "m", 1L));
        var nodes = mock(NodeCapabilities.class);
        when(nodes.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenReturn(new NodeCapabilities.Completion("回答", 7L, 2L));
        var resources = mock(WorkflowResourceAuthorization.class);
        var converter = new StudentTaskProgressConverter();
        var steps = mock(StandardStepValidator.class);
        try (var engine = new StudentWorkflowEngine(mapper, models, mock(KnowledgeAccessClient.class), resources, nodes)) {
            var workflows = new LabWorkflowServiceImpl(progressService, steps, tasks, resources, admissionService,
                    execution, mock(ExecutionClient.class), mapper, converter, engine);
            var service = new LabServiceImpl(workflows, progressService, tasks, steps,
                    mapper, converter, store, execution, stop, new MeetingNotesEvaluationStore(jdbc, mapper), nodes);
            var request = new LabRunRequest();
            request.setRequestId(UUID.randomUUID());
            request.setInputs(Map.of("q", "最初的问题"));
            request.setGraph(mapper.readValue("""
                    {"nodes":[
                      {"id":"s","data":{"type":"start","variables":[{"type":"text-input","variable":"q"}]}},
                      {"id":"m","data":{"type":"llm","model":{"provider":"p","name":"m","mode":"chat"},
                              "prompt_template":[{"role":"user","text":"{{#s.q#}}"}]}},
                      {"id":"z","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["m","text"]}]}}],
                     "edges":[{"source":"s","target":"m"},{"source":"m","target":"z"}]}
                    """, Map.class));
            var ready = new CountDownLatch(1);
            var stream = service.runStream(userId, taskId, request, mode)
                    .doOnNext(event -> ready.countDown()).doOnError(error -> ready.countDown()).collectList().toFuture();
            assertThat(ready.await(8, TimeUnit.SECONDS)).isTrue();
            if (stream.isCompletedExceptionally()) stream.get();
            var key = WorkflowRunKey.from(request, "workflow-stream", mapper);
            var run = store.findExisting(userId, taskId, mode, key);
            assertThat(run.taskVersionId()).isEqualTo(task.getPublishedVersionId());
            assertThat(queue.hasPending(userId)).isTrue();
            assertThatThrownBy(() -> tx.executeWithoutResult(ignored -> queue.checkDirect(userId)))
                    .isInstanceOf(BusinessException.class);
            var students = context.getBean(StudentRunStore.class);
            if (queued) {
                assertThat(students.claim()).isNull();
                var claim = queue.claim();
                assertThat(claim.runId()).isEqualTo(run.id());
                assertThat(queue.beginDispatch(claim)).isTrue();
                // 派发令牌已注销，重复交接不能再次启动同一运行。
                assertThat(queue.beginDispatch(claim)).isFalse();
            }
            assertThat(store.find(run.id(), userId, mode).status()).isEqualTo(WorkflowRun.Status.RUNNING);
            // 新草稿不会改变已受理运行单。回放同一请求也不能发起另一次模型调用。
            jdbc.update("UPDATE student_workflow SET graph_data='{}' WHERE id=?", run.progressId());
            var worker = new StudentRunWorker(students, engine, mapper, settings, new SimpleMeterRegistry());
            try {
                worker.poll();
                var events = stream.get(10, TimeUnit.SECONDS);
                assertThat(events.stream().filter(e -> "node_finished".equals(e.event())).count()).isEqualTo(3);
                var last = mapper.readTree(events.get(events.size() - 1).data());
                assertThat(last.at("/data/outputs/answer").asText()).isEqualTo("回答");
                assertThat(last.at("/data/total_tokens").asLong()).isEqualTo(9);
                assertThat(queue.hasPending(userId)).isFalse();
                var replay = service.runStream(userId, taskId, request, mode).collectList().block(java.time.Duration.ofSeconds(5));
                assertThat(replay).hasSize(2);
                assertThat(mapper.readTree(replay.get(1).data())).isEqualTo(last);
                var audit = store.claimAudit(run.id());
                assertThat(mapper.readTree(audit.payload()).at("/inputs/q").asText()).isEqualTo("最初的问题");
                store.acknowledgeAudit(audit);
                assertThat(store.find(run.id(), userId, mode).auditDelivered()).isTrue();
                assertThat(store.claimAudit(run.id())).isNull();
                org.mockito.Mockito.verify(nodes).complete(eq(userId), any(), any(), any(), eq(Workload.INTERACTIVE), any());
            } finally {
                worker.close();
            }
        }
    }

    @Test
    void bindingsAndInputsAreRequiredAndFrozenAtAdmission() throws Exception {
        task.setPublishedVersionId(UUID.randomUUID());
        var key = new WorkflowRunKey(UUID.randomUUID(), "frozen");
        var inputs = Map.of("text", "原题");
        var request = com.agent.training.lab.common.runtime.WorkflowRunRequest.builder().inputs(inputs).build();
        var bindings = new com.agent.training.lab.common.runtime.student.StudentWorkflowEngine.Bindings(Map.of(), Map.of());
        var payload = new WorkflowRunQueueStore.Payload("workflow", request, bindings);
        assertThatThrownBy(() -> admissionService.admit(userId, taskId, "standard", task, graph, key, null))
                .isInstanceOf(BusinessException.class);
        var run = admissionService.admit(userId, taskId, "standard", task, graph, key, payload).run();
        assertThat(jdbc.queryForObject("SELECT dag_bindings FROM lab_workflow_run WHERE id=?",
                String.class, run.id())).contains("models", "corpora");
        assertThat(jdbc.queryForObject("SELECT dag_input->>'text' FROM lab_workflow_run WHERE id=?",
                String.class, run.id())).isEqualTo("原题");
        assertThat(admissionService.admit(userId, taskId, "standard", task, graph, key, payload).created()).isFalse();
        store.requestStop(run.id());
        assertThat(store.find(run.id(), userId, "standard").stopRequested()).isTrue();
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

        finish(a.run(), WorkflowRun.Status.SUCCEEDED);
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
        finish(older, WorkflowRun.Status.SUCCEEDED);
        var newer = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "newer")).run();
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
        finish(older, WorkflowRun.Status.SUCCEEDED);
        var newer = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "rabbit-new")).run();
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

        var prepared = tx.execute(status -> evaluations.claim());
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.claim() == null))).isTrue();
        // 尚未调用引擎的领取者掉线，另一实例可接手。旧令牌不能再次启动。
        jdbc.update("UPDATE lab_workflow_evaluation SET claim_until=CURRENT_TIMESTAMP WHERE submitted_run_id=?", completed.id());
        var reclaimed = tx.execute(status -> evaluations.claim());
        assertThat(evaluations.startCase(prepared)).isFalse();
        assertThat(evaluations.startCase(reclaimed)).isTrue();
        jdbc.update("UPDATE lab_workflow_evaluation SET claim_until=CURRENT_TIMESTAMP WHERE submitted_run_id=?",
                completed.id());
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.claim() == null))).isTrue();
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(submission -> assertThat(submission.evaluationStatus()).isEqualTo("ERROR"));
    }

    @Test
    void failedCaseWriteCannotReplayStartedWorkOrOverwriteErrorAfterExpiry() throws Exception {
        task.setMeetingNotesGradingEnabled(true);
        var run = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "write failure")).run();
        finish(run, WorkflowRun.Status.SUCCEEDED);
        submit(graph);
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        var claim = tx.execute(status -> evaluations.claim());
        assertThat(evaluations.startCase(claim)).isTrue();
        var passed = evaluationCase("用例", Status.PASSED, "输出", null);
        // 模拟写回事务在提交前断开：已算出的用例结果没有持久化。
        tx.executeWithoutResult(status -> {
            assertThat(evaluations.finishCase(claim, passed, 1)).isTrue();
            status.setRollbackOnly();
        });
        jdbc.update("UPDATE lab_workflow_evaluation SET claim_until=now() WHERE submitted_run_id=?", run.id());
        assertThat(tx.execute(status -> evaluations.claim()) == null).isTrue();
        assertThat(evaluations.finishCase(claim, passed, 1)).isFalse();
        assertThat(store.listSubmissions(taskId, userId)).singleElement().satisfies(row ->
                assertThat(row.evaluationStatus()).isEqualTo("ERROR"));
        String migration = "db/migration/V20261127_evaluation_slots.sql";
        jdbc.update("UPDATE lab_evaluation_budget SET max_active=4");
        applySql(migration);
        applySql(migration);
        assertThat(jdbc.queryForObject("SELECT max_active FROM lab_evaluation_budget", Integer.class)).isEqualTo(4);
    }

    @Test
    void automaticGradingMigrationPreservesEvidenceAndStopsOldTeacherNotices() throws Exception {
        task.setMeetingNotesGradingEnabled(true);
        var run = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "old pending review")).run();
        finish(run, WorkflowRun.Status.SUCCEEDED);
        submit(graph);
        jdbc.execute("ALTER TABLE lab_workflow_evaluation DROP CONSTRAINT lab_workflow_evaluation_status_check");
        jdbc.execute("""
                ALTER TABLE lab_workflow_evaluation ADD CONSTRAINT lab_workflow_evaluation_status_check
                CHECK (status IN ('PENDING','RUNNING','PASSED','FAILED','REVIEW_REQUIRED'))
                """);
        applySql("db/migration/V20261130_submission_notifications.sql");
        var oldCases = """
                [{"name":"旧用例","status":"REVIEW_REQUIRED","inputs":{},"checks":[],"requiresReview":true}]
                """;
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status='REVIEW_REQUIRED',case_results=CAST(? AS jsonb),total_cases=1
                WHERE submitted_run_id=?
                """, oldCases, run.id());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_submission_notice_outbox WHERE kind='REVIEW_REQUIRED'",
                Integer.class)).isOne();

        String migration = "db/migration/V20261201_automatic_grading.sql";
        applySql(migration);
        applySql(migration);
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        var service = new MeetingNotesEvaluationService(evaluations, store, progressService,
                mock(TaskClient.class), mock(MeetingNotesEvaluationRunner.class));
        var archived = service.teacher(run.id());
        assertThat(archived.status()).isEqualTo(Status.ERROR);
        assertThat(archived.cases()).singleElement().extracting(MeetingNotesEvaluation.Case::status).isEqualTo(Status.ERROR);
        assertThat(mapper.readTree(evaluationCases(run.id()))).isEqualTo(mapper.readTree(oldCases));
        assertThat(jdbc.queryForList("SELECT kind FROM lab_submission_notice_outbox", String.class))
                .containsExactly("SUBMITTED");

        jdbc.update("UPDATE lab_workflow_evaluation SET status='PENDING' WHERE submitted_run_id=?", run.id());
        jdbc.update("UPDATE lab_workflow_evaluation SET status='ERROR' WHERE submitted_run_id=?", run.id());
        assertThat(jdbc.queryForList("""
                SELECT kind || ':' || verdict FROM lab_submission_notice_outbox
                WHERE recipient_id=? AND kind='RESULT_READY'
                """, String.class, userId)).containsExactly("RESULT_READY:ERROR");
    }

    @Test
    void knowledgeGradingContinuesAndKeepsUnresolvedCasesOutOfFinalScoring() {
        task.setKnowledgeQaGradingEnabled(true);
        var completed = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "knowledge submission")).run();
        finish(completed, WorkflowRun.Status.SUCCEEDED);
        submit(graph);

        assertThat(jdbc.queryForObject("SELECT evaluation_type FROM lab_workflow_evaluation WHERE submitted_run_id=?",
                String.class, completed.id())).isEqualTo("KNOWLEDGE_QA");
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        var pending = new MeetingNotesEvaluation.Case("语义评分异常", MeetingNotesEvaluation.Status.ERROR,
                Map.of(), "学生答案", java.util.List.of(), null);
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.finishCase(evaluations.claim(), pending, 2)))).isTrue();
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(submission -> assertThat(submission.evaluationStatus()).isEqualTo("PENDING"));

        var invalid = new MeetingNotesEvaluation.Case("引用无证据", MeetingNotesEvaluation.Status.FAILED,
                Map.of(), "伪造引用", java.util.List.of(), null);
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.finishCase(evaluations.claim(), invalid, 2)))).isTrue();
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(submission -> assertThat(submission.evaluationStatus()).isEqualTo("ERROR"));
    }

    @Test
    void singleCaseRetryPreservesOtherEvidenceAndRejectsStaleSnapshots() throws Exception {
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        UUID submission = createKnowledgeEvaluationWithErrors(evaluations);
        String beforeRetry = evaluationCases(submission);
        jdbc.execute("ALTER TABLE lab_workflow_evaluation DROP COLUMN retry_case_index");
        String migration = "db/migration/V20261121_knowledge_qa_case_retry.sql";
        applySql(migration);
        applySql(migration);
        assertThat(evaluationCases(submission)).isEqualTo(beforeRetry);

        assertThat(evaluations.retryCase(submission, Kind.KNOWLEDGE_QA, -1, beforeRetry)).isFalse();
        assertThat(evaluations.retryCase(submission, Kind.KNOWLEDGE_QA, 2, beforeRetry)).isFalse();
        assertThat(evaluations.retryCase(submission, Kind.KNOWLEDGE_QA, 1, "[]")).isFalse();
        assertThat(evaluations.retryCase(submission, Kind.KNOWLEDGE_QA, 1, beforeRetry)).isTrue();
        assertThat(evaluations.retryCase(submission, Kind.KNOWLEDGE_QA, 0, beforeRetry)).isFalse();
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
                .satisfies(item -> assertThat(item.evaluationStatus()).isEqualTo("ERROR"));
        assertThat(evaluations.retryCase(submission, Kind.KNOWLEDGE_QA, 0, beforeRetry)).isFalse();
    }

    @Test
    void failedOrExpiredCaseRetryLeavesEvidenceAndClearsItsClaim() {
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        UUID submission = createKnowledgeEvaluationWithErrors(evaluations);
        String beforeRetry = evaluationCases(submission);
        assertThat(evaluations.retryCase(submission, Kind.KNOWLEDGE_QA, 1, beforeRetry)).isTrue();
        var conflicting = evaluationCase("第二条", MeetingNotesEvaluation.Status.FAILED, "失败的新回答", null);
        tx.executeWithoutResult(status -> {
            var expired = evaluations.claim();
            assertThat(evaluations.startCase(expired)).isTrue();
            jdbc.update("UPDATE lab_workflow_evaluation SET claim_until=CURRENT_TIMESTAMP WHERE submitted_run_id=?", submission);
            assertThat(evaluations.claim() == null).isTrue();
            assertThat(evaluations.finishCase(expired, conflicting, 2)).isFalse();
        });
        assertThat(evaluationCases(submission)).isEqualTo(beforeRetry);
        assertThat(evaluations.retryCase(submission, Kind.KNOWLEDGE_QA, 1, beforeRetry)).isTrue();
        tx.executeWithoutResult(status -> evaluations.finish(evaluations.claim(),
                MeetingNotesEvaluation.Status.ERROR, "重判运行暂时不可用"));
        assertThat(evaluationCases(submission)).isEqualTo(beforeRetry);
        assertThat(evaluations.retryCase(submission, Kind.KNOWLEDGE_QA, 1, beforeRetry)).isTrue();
        assertThat(Boolean.TRUE.equals(tx.execute(status ->
                evaluations.finishCase(evaluations.claim(), conflicting, 2)))).isTrue();
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(item -> assertThat(item.evaluationStatus()).isEqualTo("ERROR"));
        assertThat(jdbc.queryForObject("SELECT retry_case_index FROM lab_workflow_evaluation WHERE submitted_run_id=?",
                Integer.class, submission)).isNull();
    }

    @Test
    void freeEvaluationSlotsAreSharedBetweenAnswersBeforeAnAnswerGetsAnotherCase() throws Exception {
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        jdbc.update("UPDATE lab_evaluation_budget SET max_active=2 WHERE id=1");
        UUID first = submitIndependentAnswer(userId);
        var firstCase = claimAndStart(evaluations, 3);
        var secondCase = claimAndStart(evaluations, 3);
        assertThat(firstCase.id()).isEqualTo(first);
        assertThat(secondCase.id()).isEqualTo(first);
        assertThat(List.of(firstCase.caseIndex(), secondCase.caseIndex())).containsExactly(0, 1);

        UUID other = submitIndependentAnswer(UUID.randomUUID());
        assertThat(tx.execute(status -> evaluations.claim()) == null).isTrue();
        // 第二例先返回。另一个学生此时还没拿到过位置，应先于第一份答卷的第三例。
        finishIndependentCase(evaluations, secondCase, Status.FAILED, 3);
        var peerCase = claimAndStart(evaluations, 3);
        assertThat(peerCase.id()).isEqualTo(other);
        assertThat(peerCase.caseIndex()).isZero();
        finishIndependentCase(evaluations, firstCase, Status.PASSED, 3);
        var thirdCase = claimAndStart(evaluations, 3);
        assertThat(thirdCase.id()).isEqualTo(first);
        assertThat(thirdCase.caseIndex()).isEqualTo(2);
        finishIndependentCase(evaluations, thirdCase, Status.PASSED, 3);
        var cases = mapper.readTree(evaluationCases(first));
        assertThat(cases.size()).isEqualTo(3);
        assertThat(cases.get(0).path("status").asText()).isEqualTo("PASSED");
        assertThat(cases.get(1).path("status").asText()).isEqualTo("FAILED");
        assertThat(cases.get(2).path("status").asText()).isEqualTo("PASSED");
        assertThat(store.listSubmissions(taskId, userId)).singleElement()
                .satisfies(item -> assertThat(item.evaluationStatus()).isEqualTo("FAILED"));
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.finishCase(secondCase,
                evaluationCase("过期回写", Status.PASSED, "迟到", null), 3)))).isFalse();
    }

    @Test
    void concurrentCaseCompletionsPreserveBothResultsAndOneFinalVerdict() throws Exception {
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        jdbc.update("UPDATE lab_evaluation_budget SET max_active=2 WHERE id=1");
        UUID answer = submitIndependentAnswer(userId);
        var claims = List.of(claimAndStart(evaluations, 2), claimAndStart(evaluations, 2));
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var threads = Executors.newFixedThreadPool(2);
        try {
            var completions = claims.stream().map(claim -> threads.submit(() -> {
                ready.countDown();
                start.await();
                finishIndependentCase(evaluations, claim, Status.PASSED, 2);
                return claim.caseIndex();
            })).toList();
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (var completion : completions) completion.get(10, TimeUnit.SECONDS);
            assertThat(mapper.readTree(evaluationCases(answer)).size()).isEqualTo(2);
            assertThat(store.listSubmissions(taskId, userId)).singleElement()
                    .satisfies(item -> assertThat(item.evaluationStatus()).isEqualTo("PASSED"));
            assertThat(tx.execute(status -> evaluations.claim()) == null).isTrue();
        } finally {
            start.countDown();
            threads.shutdownNow();
        }
    }

    @Test
    void expiredCaseWaitsForStartedSiblingAndKeepsEvidenceForExplicitRetry() throws Exception {
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        jdbc.update("UPDATE lab_evaluation_budget SET max_active=3 WHERE id=1");
        UUID answer = submitIndependentAnswer(userId);
        var unknown = claimAndStart(evaluations, 3);
        var sibling = claimAndStart(evaluations, 3);
        var notStarted = tx.execute(status -> evaluations.claim());
        jdbc.update("UPDATE lab_workflow_evaluation_case SET claim_until=now() WHERE claim_token=?", unknown.token());
        assertThat(tx.execute(status -> evaluations.claim()) == null).isTrue();
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.startCase(notStarted, 3)))).isFalse();
        finishIndependentCase(evaluations, sibling, Status.PASSED, 3);
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.finishCase(unknown,
                evaluationCase("迟到", Status.PASSED, "迟到", null), 3)))).isFalse();
        var detail = mapper.readTree(evaluationCases(answer));
        assertThat(detail.size()).isEqualTo(3);
        assertThat(detail.get(0).path("status").asText()).isEqualTo("ERROR");
        assertThat(detail.get(1).path("status").asText()).isEqualTo("PASSED");
        assertThat(detail.get(2).path("status").asText()).isEqualTo("ERROR");
        var service = new MeetingNotesEvaluationService(evaluations, store, progressService,
                mock(TaskClient.class), mock(MeetingNotesEvaluationRunner.class));
        assertThat(service.retryCase(answer, 2).status()).isEqualTo(Status.PENDING);
        var retry = claimAndStart(evaluations, 3);
        assertThat(retry.caseIndex()).isEqualTo(2);
        assertThat(retry.retry()).isTrue();
        finishIndependentCase(evaluations, retry, Status.PASSED, 3);
        assertThat(mapper.readTree(evaluationCases(answer)).get(1)).isEqualTo(detail.get(1));
    }

    @Test
    void upgradeContinuesPartiallyEvaluatedAnswerWithoutReplayingSavedCases() throws Exception {
        var evaluations = new MeetingNotesEvaluationStore(jdbc, mapper);
        jdbc.update("UPDATE lab_evaluation_budget SET max_active=2 WHERE id=1");
        UUID answer = submitIndependentAnswer(userId);
        var saved = evaluationCase("旧版已判用例", Status.PASSED, "历史证据", null);
        jdbc.update("UPDATE lab_workflow_evaluation SET total_cases=3, case_results=CAST(? AS jsonb) WHERE submitted_run_id=?",
                mapper.writeValueAsString(List.of(saved)), answer);
        String migration = "db/migration/V20261129_parallel_evaluation_cases.sql";
        applySql(migration);
        applySql(migration);
        var second = claimAndStart(evaluations, 3);
        var third = claimAndStart(evaluations, 3);
        assertThat(List.of(second.caseIndex(), third.caseIndex())).containsExactly(1, 2);
        finishIndependentCase(evaluations, third, Status.PASSED, 3);
        finishIndependentCase(evaluations, second, Status.PASSED, 3);
        var cases = mapper.readTree(evaluationCases(answer));
        assertThat(cases.size()).isEqualTo(3);
        assertThat(cases.get(0).path("output").asText()).isEqualTo("历史证据");
    }

    private UUID submitIndependentAnswer(UUID student) {
        task.setGenericGradingEnabled(true);
        var key = new WorkflowRunKey(UUID.randomUUID(), "independent cases");
        var run = admissionService.admit(student, taskId, "standard", task, graph, key, payload()).run();
        finish(run, WorkflowRun.Status.SUCCEEDED);
        tx.executeWithoutResult(status -> lab.submitTask(student, taskId, "standard", graph));
        return run.id();
    }

    private MeetingNotesEvaluationStore.Claim claimAndStart(MeetingNotesEvaluationStore evaluations, int total) {
        var claim = tx.execute(status -> evaluations.claim());
        assertThat(claim).isNotNull();
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.startCase(claim, total)))).isTrue();
        return claim;
    }

    private void finishIndependentCase(MeetingNotesEvaluationStore evaluations, MeetingNotesEvaluationStore.Claim claim,
                                       Status verdict, int total) {
        var result = evaluationCase("用例 " + claim.caseIndex(), verdict, "回答 " + claim.caseIndex(), null);
        assertThat(Boolean.TRUE.equals(tx.execute(status -> evaluations.finishCase(claim, result, total)))).isTrue();
    }

    private UUID createKnowledgeEvaluationWithErrors(MeetingNotesEvaluationStore evaluations) {
        task.setKnowledgeQaGradingEnabled(true);
        var run = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "retry knowledge submission")).run();
        finish(run, WorkflowRun.Status.SUCCEEDED);
        submit(graph);
        var first = evaluationCase("第一条", MeetingNotesEvaluation.Status.ERROR, "原始回答一", "第一条判题原因");
        var second = evaluationCase("第二条", MeetingNotesEvaluation.Status.ERROR, "原始回答二", "第二条判题原因");
        assertThat(Boolean.TRUE.equals(tx.execute(status ->
                evaluations.finishCase(evaluations.claim(), first, 2)))).isTrue();
        assertThat(Boolean.TRUE.equals(tx.execute(status ->
                evaluations.finishCase(evaluations.claim(), second, 2)))).isTrue();
        return run.id();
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
        var submittedGraph = Map.<String, Object>of("nodes", java.util.List.of(Map.of("id", "minutes")), "edges", java.util.List.of());
        var submitted = admit(submittedGraph, new WorkflowRunKey(UUID.randomUUID(), "submitted")).run();
        var trace = traceFor(submitted, WorkflowRun.Status.SUCCEEDED);
        trace.setInputs(Map.of("meeting", "first"));
        trace.setOutputs(Map.of("summary", "first summary"));
        trace.setParsedLogs(Map.of("steps", java.util.List.of(Map.of("event", "node_finished", "node_id", "minutes"))));
        finish(submitted, WorkflowRun.Status.SUCCEEDED, trace);
        submit(submittedGraph);

        var execution = mock(ExecutionClient.class);
        var submissions = new WorkflowSubmissionService(store, execution, mapper);
        var pending = submissions.get(submitted.id());
        assertThat(pending.graphData().at("/nodes/0/id").asText()).isEqualTo("minutes");
        assertThat(pending.workflowMode()).isEqualTo("workflow");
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
                new WorkflowRunKey(UUID.randomUUID(), "peer"), payload()).run();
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
        // 此用例把独立 schema 回退到引入交卷表之前，先移除后来引用它的考试答卷。
        jdbc.execute("DROP TABLE lab_exam_answer");
        jdbc.execute("DROP TABLE lab_workflow_evaluation_case");
        jdbc.execute("DROP TABLE lab_evaluation_answer");
        jdbc.execute("DROP TABLE lab_workflow_evaluation");
        jdbc.execute("DROP TABLE lab_workflow_submission");

        String migration = "db/migration/V20261118_preserve_workflow_submissions.sql";
        applySql(migration);
        applySql("db/migration/V20261119_meeting_notes_evaluation.sql");
        applySql("db/migration/V20261125_exam.sql");
        applySql("db/migration/V20261126_public_tests.sql");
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
    void stopIntentIsIdempotentAndNeverOverwritesTerminal() {
        var run = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "stop-request")).run();
        var stops = new WorkflowRunStopService(store);
        assertCode(() -> stops.request(UUID.randomUUID(), run.id(), "standard"), "run_not_found");
        var pending = stops.request(userId, run.id(), "standard");
        assertThat(pending.status()).isEqualTo(WorkflowRun.Status.RUNNING);
        assertThat(pending.stopRequested()).isTrue();
        assertThat(stops.request(userId, run.id(), "standard")).isEqualTo(pending);
        // 取消和成功可能竞态，终态只接受持有执行租约的执行者写入。
        finish(run, WorkflowRun.Status.SUCCEEDED);
        var completed = stops.request(userId, run.id(), "standard");
        assertThat(completed.status()).isEqualTo(WorkflowRun.Status.SUCCEEDED);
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
        return admissionService.admit(userId, taskId, "standard", task, currentGraph, key, payload());
    }

    private void submit(Map<String, Object> currentGraph) {
        tx.executeWithoutResult(status -> lab.submitTask(userId, taskId, "standard", currentGraph));
    }

    private WorkflowRunQueueStore.Payload payload() {
        return new WorkflowRunQueueStore.Payload("workflow", WorkflowRunRequest.builder().inputs(Map.of()).build(),
                new StudentWorkflowEngine.Bindings(Map.of(), Map.of()));
    }

    private void finish(WorkflowRun run, WorkflowRun.Status status) {
        finish(run, status, traceFor(run, status));
    }

    private void finish(WorkflowRun run, WorkflowRun.Status status, ExecutionTraceDTO trace) {
        var students = context.getBean(StudentRunStore.class);
        var claim = students.claim();
        assertThat(claim.run().id()).isEqualTo(run.id());
        var event = mapper.createObjectNode().put("event", "workflow_finished");
        event.putObject("data").put("status", status.name()).set("outputs", mapper.valueToTree(trace.getOutputs()));
        students.finish(claim, status, event, trace);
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

    @Test
    void incrementalRunsCannotBecomeSubmissionEvidence() {
        var graph = Map.<String, Object>of("nodes", java.util.List.of(Map.of("id", "trial")), "edges", java.util.List.of());
        var run = admit(graph, new WorkflowRunKey(UUID.randomUUID(), "sample")).run();
        jdbc.update("UPDATE lab_workflow_run SET base_run_id=? WHERE id=?", UUID.randomUUID(), run.id());
        finish(run, WorkflowRun.Status.SUCCEEDED);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> submit(graph)).hasMessageContaining("完整运行");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_workflow_submission", Integer.class)).isZero();
    }
}
