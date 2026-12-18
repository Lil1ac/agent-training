package com.agent.training.lab.core.trial;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "LAB_RUN_TEST_JDBC_URL", matches = ".+")
class KnowledgeTrialPostgresTest {
    private final String schema = "trial_it_" + UUID.randomUUID().toString().replace("-", "");
    private final ObjectMapper json = new ObjectMapper();
    private final UUID teacher = UUID.randomUUID();
    private final UUID dataset = UUID.randomUUID();
    private final UUID model = UUID.randomUUID();
    private final NodeCapabilities nodes = mock(NodeCapabilities.class);
    private final KnowledgeAccessClient access = mock(KnowledgeAccessClient.class);
    private final PlatformModelClient models = mock(PlatformModelClient.class);
    private final TaskClient tasks = mock(TaskClient.class);
    private KnowledgeTrialService service;
    private JdbcTemplate admin;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setup() throws Exception {
        admin = new JdbcTemplate(database());
        admin.execute("CREATE SCHEMA " + schema);
        var isolated = database();
        isolated.setCurrentSchema(schema);
        jdbc = new JdbcTemplate(isolated);
        jdbc.execute(new ClassPathResource("schema.sql").getContentAsString(StandardCharsets.UTF_8));
        var migration = new ClassPathResource("db/migration/V20261214_knowledge_trial.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(migration);
        jdbc.execute(migration);
        when(access.authorize(any())).thenReturn(ApiResponse.success(true));
        when(access.getGradingCorpusRevision(dataset)).thenReturn("r1");
        when(models.resolveLlm(model)).thenReturn(new PlatformModelBinding(model, "llm", "stub", "test", 7L));
        when(nodes.retrieve(eq(teacher), eq(dataset), any(), anyString(), anyInt())).thenReturn(List.of(
                new NodeCapabilities.Passage(dataset, UUID.randomUUID(), UUID.randomUUID(), "材料")));
        when(nodes.generate(eq(teacher), any(), anyString(), anyString(), anyList())).thenReturn("新回答");
        service = new KnowledgeTrialService(new KnowledgeTrialStore(jdbc, json),
                new KnowledgeTrialPlan(nodes, json), new WorkflowResourceAuthorization(access), access, models, tasks);
    }

    @AfterEach
    void close() {
        if (service != null) service.stop();
        if (admin != null) admin.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void explicitResumeRestoresCommittedAnswerAndCannotCreateOrHijackATrial() {
        var input = request(null, 50);
        assertThatThrownBy(() -> service.resume(teacher, null, input)).isInstanceOf(BusinessException.class);
        var interrupted = spy(new KnowledgeTrialStore(jdbc, json));
        doThrow(new AssertionError("模拟进程退出")).when(interrupted).complete(any(), any());
        var first = new KnowledgeTrialService(interrupted, new KnowledgeTrialPlan(nodes, json),
                new WorkflowResourceAuthorization(access), access, models, tasks);
        try {
            assertThatThrownBy(() -> first.run(teacher, input)).isInstanceOf(AssertionError.class);
        } finally {
            first.stop();
        }
        assertThatThrownBy(() -> service.resume(teacher, null, input)).isInstanceOf(BusinessException.class);
        jdbc.update("UPDATE lab_knowledge_trial SET claim_until=now()-interval '1 second'");
        assertThatThrownBy(() -> service.lookup(teacher, input)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.resume(UUID.randomUUID(), null, input)).isInstanceOf(BusinessException.class);
        var resumed = service.resume(teacher, null, input);
        assertThat(resumed.answer()).isEqualTo("新回答");
        assertThat(resumed.steps().values()).allMatch(step -> step.status() == WorkflowDag.Status.REUSED);
        assertThat(service.lookup(teacher, input)).isEqualTo(resumed);
        assertThat(jdbc.queryForObject("SELECT count(node_log) FROM lab_knowledge_trial", Integer.class)).isZero();
        verify(nodes, times(2)).retrieve(any(), any(), any(), anyString(), anyInt());
        verify(nodes).generate(any(), any(), anyString(), anyString(), anyList());
    }

    @Test
    void cannotReplayAnInterruptedRemoteTrialNode() {
        var input = request(null, 50);
        service.run(teacher, input);
        jdbc.update("""
                UPDATE lab_knowledge_trial SET claim_until=now()-interval '1 second',status='RUNNING',
                       execution=NULL,node_log='{"answer":{"key":"v1","status":"RUNNING"}}'
                """);
        assertThatThrownBy(() -> service.resume(teacher, null, input)).isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM lab_knowledge_trial", String.class)).isEqualTo("UNKNOWN");
        verify(nodes).generate(any(), any(), anyString(), anyString(), anyList());
    }

    @Test
    void deduplicatesAcrossRequestsAndForksOnlyForTheAuthorizedTeacherAndRevision() {
        var input = request(null, 50);
        var result = service.run(teacher, input);
        assertThat(result.answer()).isEqualTo("新回答");
        assertThat(service.run(teacher, input)).isEqualTo(result);
        var fork = service.run(teacher, request(result.runId(), 75));
        assertThat(fork.steps().get("semantic").status()).isEqualTo(WorkflowDag.Status.REUSED);
        assertThat(fork.steps().get("fullText").status()).isEqualTo(WorkflowDag.Status.REUSED);
        assertThat(fork.steps().get("fusion").status()).isEqualTo(WorkflowDag.Status.EXECUTED);
        var other = UUID.randomUUID();
        assertThatThrownBy(() -> service.run(other, request(result.runId(), 50))).isInstanceOf(BusinessException.class);
        when(access.getGradingCorpusRevision(dataset)).thenReturn("r2");
        assertThatThrownBy(() -> service.run(teacher, request(result.runId(), 50))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.run(teacher, input)).isInstanceOf(BusinessException.class);
        verify(nodes, times(2)).retrieve(any(), any(), any(), anyString(), anyInt());
        verify(nodes, times(2)).generate(any(), any(), anyString(), anyString(), anyList());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_workflow_evaluation", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_submission_notice_outbox", Integer.class)).isZero();
    }

    @Test
    void experimentRequiresTheStudentsSavedRetrievalNodeOnTheCurrentNonExamVersion() {
        var student = UUID.randomUUID();
        var task = UUID.randomUUID();
        var version = UUID.randomUUID();
        var published = new TaskDTO();
        published.setId(task);
        published.setPublishedVersionId(version);
        published.setPublishStatus("PUBLISHED");
        when(tasks.getTaskById(task)).thenReturn(published);
        var scope = new KnowledgeTrial.Experiment(task, version);
        var input = request(null, 50);
        assertThatThrownBy(() -> service.run(student, scope, input)).isInstanceOf(BusinessException.class);
        jdbc.update("""
                INSERT INTO student_workflow(user_id,task_id,task_version_id,mode,graph_data)
                VALUES (?,?,?,'experiment',CAST(? AS jsonb))
                """, student, task, version, """
                {"nodes":[{"data":{"type":"knowledge-retrieval","dataset_id":"%s"}}]}
                """.formatted(dataset));
        assertThatThrownBy(() -> service.run(teacher, scope, input)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(nodes);
        when(nodes.retrieve(eq(student), eq(dataset), any(), anyString(), anyInt())).thenReturn(List.of());
        when(nodes.generate(eq(student), any(), anyString(), anyString(), anyList())).thenReturn("资料不足");
        var result = service.run(student, scope, input);
        assertThat(result.answer()).isEqualTo("资料不足");
        assertThat(service.lookup(student, scope, input)).isEqualTo(result);
        // 即使同一账号同时有出题权限，也不能把调试记录带入另一个入口。
        assertThatThrownBy(() -> service.run(student, request(result.runId(), 50))).isInstanceOf(BusinessException.class);
        jdbc.update("UPDATE student_workflow SET mode='standard' WHERE user_id=?", student);
        assertThatThrownBy(() -> service.lookup(student, scope, input)).isInstanceOf(BusinessException.class);
        jdbc.update("UPDATE student_workflow SET mode='experiment' WHERE user_id=?", student);
        var exam = UUID.randomUUID();
        jdbc.update("INSERT INTO lab_exam(id,owner_id,title,starts_at,public_test) VALUES (?,?,?,now(),true)",
                exam, teacher, "隔离测试");
        jdbc.update("UPDATE student_workflow SET exam_id=? WHERE user_id=?", exam, student);
        assertThatThrownBy(() -> service.lookup(student, scope, input)).isInstanceOf(BusinessException.class);
        jdbc.update("UPDATE student_workflow SET exam_id=NULL WHERE user_id=?", student);
        published.setPublishedVersionId(UUID.randomUUID());
        assertThatThrownBy(() -> service.run(student, scope, request(result.runId(), 60))).isInstanceOf(BusinessException.class);
        verify(nodes, times(1)).generate(any(), any(), anyString(), anyString(), anyList());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_workflow_run", Integer.class)).isZero();
    }

    @Test
    void lookupNeverStartsWorkAndExpiryCannotResurrectAnOldRun() {
        var input = request(null, 50);
        assertThatThrownBy(() -> service.lookup(teacher, input)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(nodes);
        var result = service.run(teacher, input);
        assertThat(service.lookup(teacher, input)).isEqualTo(result);
        assertThatThrownBy(() -> service.lookup(UUID.randomUUID(), input)).isInstanceOf(BusinessException.class);
        jdbc.update("UPDATE lab_knowledge_trial SET expires_at=CURRENT_TIMESTAMP - INTERVAL '1 minute'");
        assertThatThrownBy(() -> service.lookup(teacher, input)).isInstanceOf(BusinessException.class);
        service.expire();
        assertThat(jdbc.queryForObject("SELECT count(execution) FROM lab_knowledge_trial", Integer.class)).isZero();
        assertThatThrownBy(() -> service.run(teacher, input)).isInstanceOf(BusinessException.class);
        verify(nodes, times(1)).generate(any(), any(), anyString(), anyString(), anyList());
    }

    @Test
    void onlyOneActiveRunAndLateWritesAreRejectedAcrossInstances() {
        var store = new KnowledgeTrialStore(jdbc, json);
        var first = request(null, 50);
        var claim = store.reserve(teacher, first.requestId(), "first");
        assertThatThrownBy(() -> service.run(teacher, request(null, 50))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(nodes);
        jdbc.update("UPDATE lab_knowledge_trial SET claim_until=clock_timestamp()-interval '1 second'");
        var another = service.run(teacher, request(null, 50));
        assertThatThrownBy(() -> store.complete(claim, new KnowledgeTrial.Execution(another, null)))
                .isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM lab_knowledge_trial WHERE run_id=?", String.class,
                first.requestId())).isEqualTo("UNKNOWN");
    }

    @Test
    void revocationDuringSearchStopsInferenceAndDiscardsPrivateResults() {
        when(access.authorize(any())).thenReturn(ApiResponse.success(true), ApiResponse.success(false));
        var first = request(null, 50);
        assertThatThrownBy(() -> service.run(teacher, first)).isInstanceOf(BusinessException.class);
        verify(nodes, never()).generate(any(), any(), anyString(), anyString(), anyList());
        assertThat(jdbc.queryForObject("SELECT count(execution) FROM lab_knowledge_trial", Integer.class)).isZero();
        when(access.authorize(any())).thenReturn(ApiResponse.success(true));
        assertThatThrownBy(() -> service.run(teacher, first)).isInstanceOf(BusinessException.class);
        verify(nodes, times(2)).retrieve(any(), any(), any(), anyString(), anyInt());
    }

    private KnowledgeTrial.Request request(UUID parent, int weight) {
        return new KnowledgeTrial.Request(UUID.randomUUID(), parent, dataset, model, "测试问题", 3, 3, weight, 4, "简短回答");
    }

    private static PGSimpleDataSource database() {
        var db = new PGSimpleDataSource();
        db.setURL(System.getenv("LAB_RUN_TEST_JDBC_URL"));
        db.setUser("postgres");
        db.setPassword(System.getenv("LAB_RUN_TEST_DB_PASSWORD"));
        return db;
    }
}
