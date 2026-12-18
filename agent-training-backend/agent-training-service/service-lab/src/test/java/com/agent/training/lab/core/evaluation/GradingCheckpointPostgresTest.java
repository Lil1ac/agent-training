package com.agent.training.lab.core.evaluation;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.KnowledgeQaGradingConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

/** 真实领取事务、聚合、教师重试与通知触发器。仅替换外部服务及模型调用。 */
@EnabledIfEnvironmentVariable(named = "LAB_RUN_TEST_JDBC_URL", matches = ".+")
class GradingCheckpointPostgresTest {
    private static final String SOURCE = "请假不超过3天由辅导员审批，超过3天由学院审批。";
    private static final String ANSWER = "由辅导员审批。[L-01]";
    private final UUID student = UUID.randomUUID();
    private final UUID task = UUID.randomUUID();
    private final UUID version = UUID.randomUUID();
    private final UUID submission = UUID.randomUUID();
    private final UUID dataset = UUID.randomUUID();
    private final UUID model = UUID.randomUUID();
    private final String schema = "grading_it_" + UUID.randomUUID().toString().replace("-", "");
    private final ObjectMapper json = new ObjectMapper();
    private final TaskClient tasks = mock(TaskClient.class);
    private final KnowledgeAccessClient knowledge = mock(KnowledgeAccessClient.class);
    private final PlatformModelClient models = mock(PlatformModelClient.class);
    private final KnowledgeQaEngine engine = mock(KnowledgeQaEngine.class);
    private final AtomicInteger executions = new AtomicInteger();
    private final List<Map<String, String>> requests = new CopyOnWriteArrayList<>();
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private JdbcTemplate admin;
    private JdbcTemplate jdbc;
    private MeetingNotesEvaluationStore store;
    private MeetingNotesEvaluationService service;
    private WorkflowRunStore runs;

    @BeforeEach
    void setup() throws Exception {
        admin = new JdbcTemplate(database());
        admin.execute("CREATE SCHEMA " + schema);
        var db = database();
        db.setCurrentSchema(schema);
        jdbc = new JdbcTemplate(db);
        jdbc.execute(new ClassPathResource("schema.sql").getContentAsString(StandardCharsets.UTF_8));
        context.register(Transactions.class);
        context.registerBean(JdbcTransactionManager.class, () -> new JdbcTransactionManager(db));
        context.registerBean(MeetingNotesEvaluationStore.class, () -> new MeetingNotesEvaluationStore(jdbc, json));
        context.refresh();
        store = context.getBean(MeetingNotesEvaluationStore.class);
        runs = new WorkflowRunStore(jdbc, json, 180);
        service = new MeetingNotesEvaluationService(store, runs, null, tasks, null);
        when(knowledge.authorize(any())).thenReturn(ApiResponse.success(true));
        when(knowledge.getGradingCorpusRevision(dataset)).thenReturn("v1");
        when(knowledge.getWorkflowRevision(dataset, student)).thenReturn("v1");
        when(models.resolveLlm(model)).thenReturn(new PlatformModelBinding(model, "llm", "stub", "judge", 1L));
    }

    @AfterEach
    void close() {
        context.close();
        if (admin != null) admin.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void retryAfterJudgeTimeoutUsesFrozenEvidenceWithoutRunningStudentModelTwice() throws Exception {
        submitQuestion();
        var studentModel = new PlatformModelBinding(UUID.randomUUID(), "llm", "stub", "student", 7L);
        var bindings = new StudentWorkflowEngine.Bindings(Map.of("m", studentModel), Map.of(dataset, "v1"));
        jdbc.update("UPDATE lab_workflow_run SET dag_bindings=?::jsonb WHERE id=?",
                json.writeValueAsString(bindings), submission);
        when(models.resolveChat("stub", "student")).thenReturn(studentModel);
        var capabilities = mock(NodeCapabilities.class);
        when(capabilities.search(eq(student), eq(dataset), any(), anyString(), eq(2), isNull(), eq("v1"), eq(Workload.GRADING))).thenReturn(List.of(
                new NodeCapabilities.Passage(dataset, UUID.randomUUID(), UUID.randomUUID(), "[L-01] " + SOURCE)));
        when(capabilities.complete(eq(student), eq(studentModel), any(), any(), eq(Workload.GRADING), any()))
                .thenReturn(new NodeCapabilities.Completion(ANSWER, 20L, 5L));
        try (var java = new StudentWorkflowEngine(json, models, knowledge,
                new WorkflowResourceAuthorization(knowledge), capabilities)) {
            var worker = worker(new KnowledgeQaEngine(json, java, capabilities));
            runUntil(worker, Status.ERROR);
            assertThat(service.teacher(submission).cases().get(0).retryMode()).isEqualTo(RetryMode.GRADE);
            assertThat(runs.forEvaluation(submission, false).bindings()).isNull();
            assertThat(service.retryCase(submission, 0).status()).isEqualTo(Status.PENDING);
            runUntil(worker, Status.PASSED);
            assertThat(requests).hasSize(2);
            assertThat(requests.get(0)).isEqualTo(requests.get(1));
            assertThat(service.teacher(submission).cases().get(0).output()).isEqualTo(ANSWER);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_run_queue_event", Integer.class)).isZero();
            org.mockito.Mockito.verify(capabilities).complete(any(), any(), any(), any(), eq(Workload.GRADING), any());
            org.mockito.Mockito.verify(capabilities).search(any(), any(), any(), anyString(), anyInt(), isNull(), eq("v1"), eq(Workload.GRADING));
        }
    }

    @Test
    void teacherRetryAfterTimeoutGradesTheSameAnswerAcrossWorkers() throws Exception {
        submitQuestion();
        runUntil(Status.ERROR);
        var migration = new ClassPathResource("db/migration/V20261214_evaluation_answer.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(migration);
        jdbc.execute(migration);
        assertThat(service.teacher(submission).cases().get(0).retryMode()).isEqualTo(RetryMode.GRADE);
        assertThat(service.retryCase(submission, 0).status()).isEqualTo(Status.PENDING);
        runUntil(Status.PASSED);
        assertThat(executions.get()).isOne();
        assertThat(requests).hasSize(2);
        assertThat(requests.get(1)).isEqualTo(requests.get(0));
        assertThat(service.teacher(submission).cases()).singleElement()
                .satisfies(result -> assertThat(result.output()).isEqualTo(ANSWER));
        assertThat(json.writeValueAsString(service.studentSubmission(student, submission)))
                .doesNotContain(ANSWER, SOURCE, "L-01", "studentAnswer");
    }

    @Test
    void genericRetryKeepsTheJudgedFieldEvenWhenItIsBeyondTheDisplayLimit() throws Exception {
        var rule = new GenericGradingConfig.Check("fact", "检查事实", GenericGradingConfig.CheckType.SEMANTIC,
                "answer", null, GenericGradingConfig.OutputFormat.TEXT, null, null, null, "引用给定条款", null, null, SOURCE);
        var test = new GenericGradingConfig.Case("双输出", Map.of("question", "请假3天谁审批？"), List.of(rule));
        when(tasks.getGenericGrading(task, version)).thenReturn(
                new GenericGradingConfig(1, true, null, model, List.of(test), null, "stub", "judge", 1L));
        when(engine.executeWithEvidence(anyMap(), anyMap(), any(), any(), anySet(), any(), any(), anyMap())).thenAnswer(call -> {
            executions.incrementAndGet();
            var outputs = json.createObjectNode().put("padding", "x".repeat(48_000)).put("answer", ANSWER);
            return new KnowledgeQaEngine.EvidenceResult(json.valueToTree(Map.of("status", "succeeded",
                    "outputs", outputs)), Map.of(), Map.of());
        });
        when(engine.judge(any(), any(), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            requests.add(Map.of("instructions", call.getArgument(5), "requirement", call.getArgument(6)));
            if (requests.size() == 1) throw new CompletionException(new TimeoutException());
            return verdict(List.of(Map.of("code", "fact", "status", "PASSED", "message", "已核对", "evidence", "E001")));
        });
        submit(Kind.GENERIC, """
                {"nodes":[
                  {"id":"s","data":{"type":"start","variables":[{"variable":"question","type":"paragraph","required":true}]}},
                  {"id":"e","data":{"type":"end","outputs":[
                    {"variable":"padding","value_selector":["s","question"]},
                    {"variable":"answer","value_selector":["s","question"]}]}}
                ],"edges":[{"source":"s","target":"e"}]}
                """);
        runUntil(Status.ERROR);
        assertThat(service.teacher(submission).cases().get(0).output()).hasSize(48_000).doesNotContain(ANSWER);
        service.retryCase(submission, 0);
        runUntil(Status.PASSED);
        assertThat(executions.get()).isOne();
        assertThat(requests).hasSize(2);
        assertThat(requests.get(0).get("requirement")).contains(ANSWER).doesNotContain("padding");
        assertThat(requests.get(1)).isEqualTo(requests.get(0));
    }

    @Test
    void anotherWorkerCanRegradeTheFrozenAgentWithoutAnEngineOrASecondToolCall() throws Exception {
        var path = json.readTree("""
                {"agentId":"m","maxTokens":24,"paths":[[
                 {"tool":"math.calculate","arguments":{"left":6,"op":"*","right":7},"cite":"value"}]]}
                """);
        var process = new GenericGradingConfig.Check("path", "复核计算步骤", GenericGradingConfig.CheckType.TRAJECTORY,
                "answer", null, GenericGradingConfig.OutputFormat.TEXT, null, path, null, null, null, null, null);
        var semantic = new GenericGradingConfig.Check("fact", "答案正确", GenericGradingConfig.CheckType.SEMANTIC,
                "answer", null, GenericGradingConfig.OutputFormat.TEXT, null, null, null, "只回答结果数字", null, null, "42");
        var test = new GenericGradingConfig.Case("隐藏乘法", Map.of("q", "六乘七"), List.of(process, semantic));
        when(tasks.getGenericGrading(task, version)).thenReturn(
                new GenericGradingConfig(1, true, null, model, List.of(test), null, "stub", "judge", 1L));
        submit(Kind.GENERIC, """
                {"nodes":[
                  {"id":"s","data":{"type":"start","variables":[{"variable":"q","type":"paragraph","required":true}]}},
                  {"id":"m","data":{"type":"agent","model":{"provider":"stub","name":"student","mode":"chat"},
                      "instruction":"使用计算器","query":"{{#s.q#}}","max_steps":2,"tools":["math.calculate"]}},
                  {"id":"e","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["m","text"]}]}}
                ],"edges":[{"source":"s","target":"m"},{"source":"m","target":"e"}]}
                """);
        var studentModel = new PlatformModelBinding(UUID.randomUUID(), "llm", "stub", "student", 7L);
        var bindings = new StudentWorkflowEngine.Bindings(Map.of("m", studentModel), Map.of());
        jdbc.update("UPDATE lab_workflow_run SET dag_bindings=?::jsonb WHERE id=?",
                json.writeValueAsString(bindings), submission);
        when(models.resolveChat("stub", "student")).thenReturn(studentModel);
        var capabilities = mock(NodeCapabilities.class);
        when(capabilities.complete(eq(student), eq(studentModel), any(), any(), eq(Workload.GRADING), any()))
                .thenReturn(new NodeCapabilities.Completion("""
                        {"type":"tool","name":"math.calculate","arguments":{"left":6,"op":"*","right":7}}
                        """, 10L, 2L))
                .thenReturn(new NodeCapabilities.Completion("""
                        {"type":"final","text":"42"}
                        """, 10L, 2L));
        when(engine.judge(any(), any(), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            requests.add(Map.of("instructions", call.getArgument(5), "requirement", call.getArgument(6)));
            if (requests.size() == 1) throw new CompletionException(new TimeoutException());
            return verdict(List.of(Map.of("code", "fact", "status", "PASSED", "message", "数值正确", "evidence", "E001")));
        });

        try (var workflow = new StudentWorkflowEngine(json, models, knowledge,
                new WorkflowResourceAuthorization(knowledge), capabilities)) {
            runUntil(worker(new KnowledgeQaEngine(json, workflow, capabilities)), Status.ERROR);
        }
        var saved = service.teacher(submission).cases().get(0);
        assertThat(saved.retryMode()).isEqualTo(RetryMode.GRADE);
        assertThat(saved.checks()).singleElement().satisfies(check -> {
            assertThat(check.status()).isEqualTo(Status.PASSED);
            assertThat(check.message()).contains("math.calculate", "24 tokens");
        });

        // 原执行器已经关闭。新评测 Worker 即使拿不到学生引擎，仍应能用原始材料完成判分。
        var inaccessible = mock(KnowledgeQaEngine.class);
        assertThat(service.retryCase(submission, 0).status()).isEqualTo(Status.PENDING);
        runUntil(worker(inaccessible), Status.PASSED);
        verifyNoInteractions(inaccessible);
        org.mockito.Mockito.verify(capabilities, times(2)).complete(
                eq(student), eq(studentModel), any(), any(), eq(Workload.GRADING), any());
        var completed = service.teacher(submission).cases().get(0);
        assertThat(completed.checks()).isEqualTo(saved.checks());
        assertThat(completed.output()).isEqualTo(saved.output());
        assertThat(requests).hasSize(2);
        assertThat(requests.get(1)).isEqualTo(requests.get(0));
        assertThat(json.writeValueAsString(service.studentSubmission(student, submission)))
                .doesNotContain("隐藏乘法", "math.calculate", "六乘七");
    }

    @Test
    void pendingAnswerSurvivesAConcurrentSiblingAbort() throws Exception {
        submitQuestion();
        jdbc.update("UPDATE lab_evaluation_budget SET max_active=2");
        var first = store.claim();
        assertThat(store.startCase(first, 2)).isTrue();
        var sibling = store.claim();
        assertThat(store.startCase(sibling, 2)).isTrue();
        // 第二例已启动，第一例失联不能阻止第二例交回原答案。
        store.finish(first, Status.ERROR, "第一例运行中断");
        var work = new GradingWork(new Case("第二例", Status.PENDING, Map.of(), ANSWER, List.of(), null), List.of());
        assertThat(store.queueGrade(sibling, version, "policy", work)).isTrue();
        var result = service.teacher(submission);
        assertThat(result.status()).isEqualTo(Status.ERROR);
        assertThat(result.cases().get(0).retryMode()).isEqualTo(RetryMode.RUN);
        assertThat(result.cases().get(1).output()).isEqualTo(ANSWER);
        assertThat(result.cases().get(1).retryMode()).isEqualTo(RetryMode.GRADE);
    }

    @Test
    void gradingDoesNotReparseTheStudentGraphOrRepeatAStageWhenPolicyChanges() throws Exception {
        submitQuestion();
        var worker = worker();
        worker.execute(store.claim());
        assertThat(store.find(submission).cases()).isEmpty();
        // 仅保留提交身份和任务版本可读，补评不应依赖历史图能否在新版本反序列化。
        jdbc.update("UPDATE lab_workflow_run SET graph_data='[]'::jsonb WHERE id=?", submission);
        worker.execute(store.claim());
        assertThat(requests).hasSize(1);
        var changed = new KnowledgeQaGradingConfig.Case("边界", "请假3天谁审批？", "学院", SOURCE, "L-01");
        when(tasks.getKnowledgeQaGrading(task, version)).thenReturn(
                new KnowledgeQaGradingConfig(true, dataset, model, List.of(changed), "v1", "stub", "judge", 1L));
        service.retryCase(submission, 0);
        runUntil(Status.ERROR);
        assertThat(executions.get()).isOne();
        assertThat(requests).hasSize(1);
        assertThat(service.teacher(submission).cases().get(0).output()).isEqualTo(ANSWER);
    }

    @Test
    void lostGradingWorkerPreservesAnswerAndFencesItsLateResult() throws Exception {
        submitQuestion();
        // 在作答已提交、评分尚未启动的事务边界模拟进程退出。
        var first = store.claim();
        worker().execute(first);
        var grading = store.claim();
        assertThat(grading).isNotNull();
        assertThat(store.startCase(grading, 1)).isTrue();
        jdbc.update("UPDATE lab_workflow_evaluation_case SET claim_until=now() WHERE claim_token=?", grading.token());
        assertThat(store.claim()).isNull();
        var expired = service.teacher(submission);
        assertThat(expired.status()).isEqualTo(Status.ERROR);
        assertThat(expired.cases().get(0).output()).isEqualTo(ANSWER);
        assertThat(store.finishCase(grading, new Case("迟到", Status.FAILED, Map.of(), null, List.of(), null), 1)).isFalse();
        service.retryCase(submission, 0);
        assertThatThrownBy(() -> service.retryCase(submission, 0)).hasMessageContaining("暂无可重试");
        runUntil(Status.ERROR);
        service.retryCase(submission, 0);
        runUntil(Status.PASSED);
        assertThat(executions.get()).isOne();
        assertThat(requests).hasSize(2);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM lab_submission_notice_outbox WHERE submitted_run_id=? AND verdict='PASSED'
                """, Integer.class, submission)).isOne();
    }

    @Test
    void missingHistoricalGradingMaterialNeverFallsBackToStudentExecution() throws Exception {
        submitQuestion();
        runUntil(Status.ERROR);
        // 原始评分材料缺失时，拒绝重跑可能带来副作用的学生图。
        jdbc.update("DELETE FROM lab_evaluation_answer WHERE submitted_run_id=?", submission);
        jdbc.update("UPDATE lab_workflow_evaluation SET case_results=case_results #- '{0,retryMode}' WHERE submitted_run_id=?",
                submission);
        assertThat(service.teacher(submission).cases().get(0).retryMode()).isEqualTo(RetryMode.UNAVAILABLE);
        assertThatThrownBy(() -> service.retryCase(submission, 0)).hasMessageContaining("原始评分材料");
        assertThat(store.claim()).isNull();
        assertThat(executions.get()).isOne();
    }

    @Test
    void busyJudgeIsRescheduledAndRevokedAccessCannotSendEvidence() throws Exception {
        submitQuestion();
        worker().execute(store.claim());
        var judge = store.claim();
        assertThat(judge.gradeOnly()).isTrue();
        doThrow(new MeetingNotesEvaluationRunner.CapacityUnavailable())
                .when(engine).judge(any(), any(), any(), any(), any(), any(), any(), any());
        worker().execute(judge);
        assertThat(service.teacher(submission).status()).isEqualTo(Status.PENDING);
        assertThat(store.claim()).isNull();
        jdbc.update("UPDATE lab_workflow_evaluation_case SET available_at=now() WHERE submitted_run_id=?", submission);
        when(knowledge.authorize(any())).thenReturn(ApiResponse.success(false));
        runUntil(Status.ERROR);
        assertThat(service.teacher(submission).cases().get(0).output()).isEqualTo(ANSWER);
        verify(engine, times(1)).judge(any(), any(), any(), any(), any(), any(), any(), any());
        assertThat(executions.get()).isOne();
    }

    private void submitQuestion() throws Exception {
        var test = new KnowledgeQaGradingConfig.Case("边界", "请假3天谁审批？", "辅导员", SOURCE, "L-01");
        when(tasks.getKnowledgeQaGrading(task, version)).thenReturn(
                new KnowledgeQaGradingConfig(true, dataset, model, List.of(test), "v1", "stub", "judge", 1L));
        when(engine.execute(anyMap(), anyMap(), any(), any(), anyString(), any(), any())).thenAnswer(call -> {
                var answer = executions.incrementAndGet() == 1 ? ANSWER : "由学院审批。[L-01]";
                var hit = Map.of("metadata", Map.of("dataset_id", dataset), "content", "[L-01] " + SOURCE);
                return new KnowledgeQaEngine.Result(json.valueToTree(Map.of("status", "succeeded",
                        "outputs", Map.of("answer", answer))), json.valueToTree(Map.of("result", List.of(hit))));
        });
        when(engine.judge(any(), any(), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            Map<String, String> request = Map.of("instructions", call.getArgument(5), "requirement", call.getArgument(6));
            requests.add(request);
            if (requests.size() == 1) throw new CompletionException(new TimeoutException());
            String answer = json.readTree(request.get("requirement")).path("studentAnswer").asText();
            var items = KnowledgeQaJudge.CRITERIA.stream().map(code -> Map.of("code", code,
                    "status", "PASSED", "message", "已核对", "evidence", answer)).toList();
            return verdict(items);
        });
        submit(Kind.KNOWLEDGE_QA, """
                {"nodes":[
                  {"id":"s","data":{"type":"start","variables":[{"variable":"question","type":"paragraph","required":true}]}},
                  {"id":"k","data":{"type":"knowledge-retrieval","dataset_id":"%s","query_variable_selector":["s","question"],
                      "retrieval":{"top_k":2}}},
                  {"id":"m","data":{"type":"llm","context":{"enabled":true,"variable_selector":["k","result"]},
                      "model":{"provider":"stub","name":"student","mode":"chat"},
                      "prompt_template":[{"role":"user","text":"{{#s.question#}} {{#context#}}"}]}},
                  {"id":"e","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["m","text"]}]}}
                ],"edges":[{"source":"s","target":"k"},{"source":"k","target":"m"},{"source":"m","target":"e"}]}
                """.formatted(dataset));
    }

    private String verdict(List<Map<String, String>> items) throws Exception {
        return json.writeValueAsString(Map.of("judgments", items));
    }

    private void submit(Kind kind, String graph) {
        var progress = UUID.randomUUID();
        jdbc.update("INSERT INTO student_workflow(id, user_id, task_id) VALUES (?, ?, ?)", progress, student, task);
        jdbc.update("""
                INSERT INTO lab_workflow_run(id, progress_id, user_id, task_id, task_version_id, mode, request_id, request_hash,
                graph_revision, graph_data, dag_bindings, status, reconcile_at, finished_at)
                VALUES (?, ?, ?, ?, ?, 'standard', ?, 'test', 1, CAST(? AS jsonb),
                        '{"models":{},"corpora":{},"endpoints":{}}', 'SUCCEEDED', now(), now())
                """, submission, progress, student, task, version, UUID.randomUUID(), graph);
        jdbc.update("INSERT INTO lab_workflow_submission(submitted_run_id) VALUES (?)", submission);
        store.enqueue(submission, kind);
    }

    private MeetingNotesEvaluationWorker worker() {
        return worker(engine);
    }

    private MeetingNotesEvaluationWorker worker(KnowledgeQaEngine studentEngine) {
        var judge = new KnowledgeQaJudge(engine, models, json);
        var runner = new KnowledgeQaEvaluationRunner(knowledge, new WorkflowResourceAuthorization(knowledge), studentEngine, judge, json);
        var generic = new GenericEvaluationRunner(knowledge, new WorkflowResourceAuthorization(knowledge), studentEngine,
                new GenericEvaluationJudge(engine, models, json), json);
        return new MeetingNotesEvaluationWorker(store, runs, tasks, null, runner, generic, json, new SimpleMeterRegistry());
    }

    private void runUntil(Status status) {
        runUntil(worker(), status);
    }

    private void runUntil(MeetingNotesEvaluationWorker worker, Status status) {
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(60)).untilAsserted(() -> {
            worker.poll();
            assertThat(service.teacher(submission).status()).isEqualTo(status);
        });
    }

    private static PGSimpleDataSource database() {
        var db = new PGSimpleDataSource();
        db.setURL(System.getenv("LAB_RUN_TEST_JDBC_URL"));
        db.setUser("postgres");
        db.setPassword(System.getenv("LAB_RUN_TEST_DB_PASSWORD"));
        return db;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Transactions {}
}
