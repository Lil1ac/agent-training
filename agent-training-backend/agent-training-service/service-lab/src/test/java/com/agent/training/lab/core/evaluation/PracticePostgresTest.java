package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.PracticeProblem;
import com.agent.training.task.dto.TaskDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "LAB_RUN_TEST_JDBC_URL", matches = ".+")
class PracticePostgresTest {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private final UUID user = UUID.randomUUID();
    private final UUID task = UUID.randomUUID();
    private final UUID version = UUID.randomUUID();
    private final UUID progress = UUID.randomUUID();

    @Test
    void submitsOnceKeepsWorkingAndRedactsPrivateEvidence() throws Exception {
        var db = new PGSimpleDataSource();
        db.setURL(System.getenv("LAB_RUN_TEST_JDBC_URL"));
        db.setUser("postgres");
        db.setPassword(System.getenv("LAB_RUN_TEST_DB_PASSWORD"));
        var jdbc = new JdbcTemplate(db);
        String schema = "practice_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE SCHEMA " + schema);
        try {
            db.setCurrentSchema(schema);
            for (var resource : List.of("schema.sql", "db/migration/V20261216_practice_workspace.sql",
                    "db/migration/V20261216_practice_workspace.sql", "db/migration/V20261216_practice.sql",
                    "db/migration/V20261216_practice.sql")) {
                jdbc.execute(new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8));
            }
            exercise(jdbc);
        } finally {
            jdbc.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    private void exercise(JdbcTemplate jdbc) throws Exception {
        var store = new PracticeStore(new NamedParameterJdbcTemplate(jdbc), JSON);
        var runs = new WorkflowRunStore(jdbc, JSON, 180);
        var evaluations = new MeetingNotesEvaluationStore(jdbc, JSON);
        var students = mock(StudentTaskProgressService.class);
        var saved = new StudentTaskProgress();
        saved.setTaskVersionId(version);
        saved.setId(progress);
        when(students.getForUpdate(user, task, "experiment")).thenReturn(saved);
        var tasks = mock(TaskClient.class);
        var open = new GenericGradingConfig.Case("公开", Map.of("q", "校园"), List.of(), "答复", 1, null, null);
        var hidden = new GenericGradingConfig.Case("私有用例", Map.of("q", "隐藏输入"), List.of(), null, 2, null, null);
        var settings = new PracticeProblem.Settings("A1", "输入", "输出", List.of(), null, null, null, null, null);
        var config = new GenericGradingConfig(1, true, null, null, List.of(open, hidden), null, null, null, null, settings);
        var dto = new TaskDTO();
        dto.setId(task);
        dto.setName("查询");
        dto.setPractice(PracticeProblem.from(config));
        dto.setGenericGradingEnabled(true);
        dto.setPublishStatus("PUBLISHED");
        dto.setPublishedVersionId(version);
        when(tasks.getTaskById(task)).thenReturn(dto);
        when(tasks.getGenericGrading(task, version)).thenReturn(config);
        var workspace = new PracticeWorkspace(jdbc, tasks, JSON);
        var graph = JSON.readTree("""
                {"flowVersion":"training.flow/1","nodes":[{"id":"s","position":{"x":0,"y":0},
                "data":{"type":"start","variables":[]}}],"edges":[]}
                """);
        var firstEdit = new PracticeWorkspace.Edit(version, 0, graph, "资料笔记");
        assertThat(workspace.save(user, task, "starter", firstEdit).revision()).isOne();
        assertThat(workspace.read(user, task, version, "starter").note()).isEqualTo("资料笔记");
        assertThat(workspace.read(UUID.randomUUID(), task, version, "starter").revision()).isZero();
        assertThat(workspace.read(user, task, version, "blank").revision()).isZero();
        assertThat(workspace.save(user, task, "blank", firstEdit).revision()).isOne();
        assertThatThrownBy(() -> workspace.save(user, task, "starter", firstEdit)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> workspace.read(user, task, UUID.randomUUID(), "starter")).isInstanceOf(BusinessException.class);
        assertThat(workspace.save(user, task, "starter", new PracticeWorkspace.Edit(version, 1, graph, "新版")).revision())
                .isEqualTo(2);
        assertThat(workspace.read(user, task, version, "blank").note()).isEqualTo("资料笔记");
        var star = new PracticeWorkspace.Toggle(true, 0);
        workspace.star(user, task, star);
        assertThat(workspace.favorites(user)).extracting(PracticeWorkspace.Star::taskId).containsExactly(task);
        assertThat(workspace.favorites(UUID.randomUUID())).isEmpty();
        assertThatThrownBy(() -> workspace.star(user, task, star)).isInstanceOf(BusinessException.class);
        workspace.star(user, task, new PracticeWorkspace.Toggle(false, 1));
        assertThat(workspace.favorites(user).get(0).active()).isFalse();
        var app = new PracticeService(tasks, students, runs, store, evaluations, null, JSON,
                new TransactionTemplate(new JdbcTransactionManager(jdbc.getDataSource())));
        jdbc.update("""
                INSERT INTO student_workflow (id,user_id,task_id,task_version_id,mode,status,graph_data)
                VALUES (?,?,?,?,'experiment','IN_PROGRESS','{"graph":{}}')
                """, progress, user, task, version);
        var first = run(jdbc);
        var answer = new PracticeService.Answer(version, first, "blank", Map.of("graph", Map.of()));
        assertThatThrownBy(() -> app.sample(user, task, 1, answer)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> app.submit(user, task, new PracticeService.Answer(version, first, "blank", Map.of())))
                .isInstanceOf(BusinessException.class);
        assertThat(app.submit(user, task, answer)).isEqualTo(first);
        assertThat(app.submit(user, task, answer)).isEqualTo(first);
        assertThat(runs.forEvaluation(first, true)).isNotNull();
        assertThat(store.history(user, null, 1, 10).getTotal()).isOne();
        assertThat(app.report(user, first).attempt().score()).isNull();
        assertThat(store.caseStats(task)).isEmpty();
        assertThatThrownBy(() -> app.report(UUID.randomUUID(), first)).isInstanceOf(BusinessException.class);
        var passed = new Case(open.name(), Status.PASSED, open.inputs(), "答复", List.of(), null);
        var failed = new Case(hidden.name(), Status.FAILED, hidden.inputs(), "秘密", List.of(
                new Check("hidden", Status.FAILED, "内部规则")), null);
        finish(jdbc, first, passed, failed);
        var report = app.report(user, first);
        assertThat(report.attempt().score()).isEqualTo(33);
        assertThat(JSON.writeValueAsString(report)).contains("答复", "公开")
                .doesNotContain("私有用例", "秘密", "隐藏输入", "内部规则");
        assertThat(store.standings(user, List.of(UUID.randomUUID()), 1, 10).getItems()).isEmpty();
        var second = run(jdbc);
        app.submit(user, task, new PracticeService.Answer(version, second, "starter", answer.graph()));
        finish(jdbc, second, passed, new Case(hidden.name(), Status.PASSED, hidden.inputs(), "秘密", List.of(), null));
        assertThat(store.progress(user)).singleElement().satisfies(row -> {
            assertThat(row.best()).isEqualTo(100);
            assertThat(row.attempts()).isEqualTo(2);
        });
        assertThat(store.standings(user, List.of(version), 1, 10).getItems()).singleElement()
                .satisfies(row -> assertThat(row.solved()).isOne());
        assertThat(store.history(null, task, 1, 1).getTotal()).isEqualTo(2);
        assertThat(app.report(user, first).attempt().score()).isEqualTo(33);
        assertThat(store.caseStats(task)).containsExactly(
                new PracticeStore.CaseStats(version, 0, "公开", true, 1, 2, 2),
                new PracticeStore.CaseStats(version, 1, "私有用例", false, 2, 1, 2));
        assertThat(store.caseStats(UUID.randomUUID())).isEmpty();
        // 异常需要补评，不能把前面已运行的部分用例提前计入分母。
        jdbc.update("UPDATE lab_workflow_evaluation SET status='ERROR' WHERE submitted_run_id=?", first);
        assertThat(store.caseStats(task)).extracting(PracticeStore.CaseStats::attempts).containsExactly(1L, 1L);
        verify(students, never()).markSubmitted(any(), any());
    }

    private UUID run(JdbcTemplate jdbc) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lab_workflow_run(id,progress_id,user_id,task_id,task_version_id,mode,request_id,request_hash,
                    graph_revision,graph_data,status,reconcile_at) VALUES (?,?,?,?,?,'experiment',gen_random_uuid(),
                    'ok',0,'{"graph":{}}','SUCCEEDED',now())
                """, id, progress, user, task, version);
        return id;
    }

    private void finish(JdbcTemplate jdbc, UUID id, Case first, Case second) throws Exception {
        jdbc.update("""
                UPDATE lab_workflow_evaluation SET status=?,total_cases=2,case_results=CAST(? AS jsonb)
                WHERE submitted_run_id=?
                """, second.status().name(), JSON.writeValueAsString(List.of(first, second)), id);
    }
}
