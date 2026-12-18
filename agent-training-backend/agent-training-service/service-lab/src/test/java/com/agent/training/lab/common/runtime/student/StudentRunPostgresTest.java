package com.agent.training.lab.common.runtime.student;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.common.workflow.plan.WorkflowCompiler;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunQueueProperties;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.lab.common.runtime.dag.NodeJournal;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "LAB_RUN_TEST_JDBC_URL", matches = ".+")
class StudentRunPostgresTest {
    private final UUID user = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final ObjectMapper json = new ObjectMapper();
    private final String schema = "student_dag_" + id.toString().replace("-", "");
    private final PlatformModelClient models = mock(PlatformModelClient.class);
    private final NodeCapabilities nodes = mock(NodeCapabilities.class);
    private final StudentWorkflowEngine engine = new StudentWorkflowEngine(json, models, mock(KnowledgeAccessClient.class),
            mock(WorkflowResourceAuthorization.class), nodes);
    private JdbcTemplate jdbc;
    private JdbcTemplate admin;
    private StudentRunStore store;
    private WorkflowRunStore runs;
    private StudentRunWorker worker;
    private StudentWorkflowEngine.Prepared prepared;
    private final WorkflowRunQueueProperties settings = new WorkflowRunQueueProperties();

    @BeforeEach
    void setUp() throws Exception {
        var db = database();
        admin = new JdbcTemplate(database());
        admin.execute("CREATE SCHEMA " + schema);
        db.setCurrentSchema(schema);
        jdbc = new JdbcTemplate(db);
        jdbc.execute(new ClassPathResource("schema.sql").getContentAsString(StandardCharsets.UTF_8));
        jdbc.execute(new ClassPathResource("db/migration/V20261214_node_journal.sql").getContentAsString(StandardCharsets.UTF_8));
        jdbc.execute(new ClassPathResource("db/migration/V20261215_incremental_run.sql").getContentAsString(StandardCharsets.UTF_8));
        runs = new WorkflowRunStore(jdbc, json, 180);
        store = new StudentRunStore(jdbc, json, runs, settings);
        worker = new StudentRunWorker(store, engine, json, settings, new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
        var model = new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "m", 2L);
        when(models.resolveChat("p", "m")).thenReturn(model);
        when(nodes.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenReturn(new NodeCapabilities.Completion("第一次答案", 7L, 2L));
        String graph = """
                {"nodes":[
                  {"id":"s","data":{"type":"start","variables":[{"type":"text-input","variable":"q"}]}},
                  {"id":"m","data":{"type":"llm","model":{"provider":"p","name":"m","mode":"chat"},
                          "prompt_template":[{"role":"user","text":"{{#s.q#}}"}]}},
                  {"id":"z","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["m","text"]}]}}],
                 "edges":[{"source":"s","target":"m"},{"source":"m","target":"z"}]}
                """;
        prepared = engine.prepare(user, json.readValue(graph, Map.class), Map.of("q", "第一次输入"));
        jdbc.update("""
                INSERT INTO student_workflow (id,user_id,task_id,task_version_id,mode,graph_data)
                VALUES (?, ?, gen_random_uuid(), gen_random_uuid(), 'experiment', ?::jsonb)
                """, id, user, graph);
        jdbc.update("""
                INSERT INTO lab_workflow_run (id,progress_id,user_id,task_id,task_version_id,mode,request_id,
                    request_hash,graph_revision,graph_data,status,reconcile_at,dag_input,dag_bindings,dag_lease_until)
                SELECT id,id,user_id,task_id,task_version_id,mode,gen_random_uuid(),'frozen',graph_revision,graph_data,
                    'RUNNING',now()+interval '180 seconds',?::jsonb,?::jsonb,now() FROM student_workflow
                """, prepared.inputs().toString(), json.writeValueAsString(prepared.bindings()));
    }

    @Test
    void conversationReusesSuccessfulParentAndRejectsStaleOrResetChains() throws Exception {
        jdbc.update("DELETE FROM lab_workflow_run");
        jdbc.execute(new ClassPathResource("db/migration/V20261214_native_chat.sql").getContentAsString(StandardCharsets.UTF_8));
        String graph = """
                {"nodes":[{"id":"s","data":{"type":"start"}},
                {"id":"m","data":{"type":"llm","model":{"provider":"p","name":"m","mode":"chat"},
                 "prompt_template":[{"role":"system","text":"导师"},{"role":"user","text":"{{#s.query#}}"}]}},
                {"id":"end","data":{"type":"answer","answer":"{{#m.text#}}"}}],
                "edges":[{"source":"s","target":"m"},{"source":"m","target":"end"}]}
                """;
        jdbc.update("UPDATE student_workflow SET graph_data=?::jsonb", graph);
        var one = chatRun("第一问", null, null);
        worker.execute(store.claim());
        var result = json.readTree(runs.find(one.id(), user, "experiment").terminalEvent()).path("data");
        String thread = result.path("conversation_id").asText();
        assertThat(thread).isNotBlank();
        assertThat(result.path("message_id").asText()).isEqualTo(one.id().toString());
        var two = chatRun("追问", thread, one.id().toString());
        assertThatThrownBy(() -> chatRun("重复续写", thread, one.id().toString())).hasMessageContaining("会话");
        worker.execute(store.claim());
        verify(nodes).complete(eq(user), any(), eq(java.util.List.of(
                new NodeCapabilities.Message("system", "导师"), new NodeCapabilities.Message("user", "第一问"),
                new NodeCapabilities.Message("assistant", "第一次答案"), new NodeCapabilities.Message("user", "追问"))), any(), eq(Workload.INTERACTIVE), any());
        assertThat(jdbc.queryForObject("SELECT audit_payload->>'conversationId' FROM lab_workflow_run WHERE id=?",
                String.class, two.id())).isEqualTo(thread);
        UUID threadId = UUID.fromString(thread);
        var snapshot = store.conversation(user, one.taskId(), "experiment", threadId);
        assertThat(snapshot.parentMessageId()).isEqualTo(two.id());
        assertThat(snapshot.turn()).isEqualTo(2);
        assertThat(snapshot.messages()).extracting(Conversation.Pair::question).containsExactly("第一问", "追问");
        assertThatThrownBy(() -> store.conversation(UUID.randomUUID(), one.taskId(), "experiment", threadId))
                .hasMessageContaining("会话");
        assertThatThrownBy(() -> store.conversation(user, one.taskId(), "standard", threadId))
                .hasMessageContaining("会话");
        assertThatThrownBy(() -> chatRun("父消息过期", thread, one.id().toString())).hasMessageContaining("会话");
        jdbc.update("UPDATE lab_workflow_run SET user_id=gen_random_uuid() WHERE id=?", two.id());
        assertThatThrownBy(() -> chatRun("跨账号", thread, two.id().toString())).hasMessageContaining("会话");
        jdbc.update("UPDATE lab_workflow_run SET user_id=? WHERE id=?", user, two.id());
        jdbc.update("UPDATE student_workflow SET graph_revision=graph_revision+1");
        assertThatThrownBy(() -> store.conversation(user, one.taskId(), "experiment", threadId))
                .hasMessageContaining("会话");
        assertThatThrownBy(() -> chatRun("重置后", thread, two.id().toString())).hasMessageContaining("会话");
        assertThatThrownBy(() -> chatRun("未指定父消息", thread, null)).hasMessageContaining("会话");
    }

    @Test
    void onlyConfirmedFailuresOrStopsAllowRetryFromSameParent() throws Exception {
        jdbc.update("DELETE FROM lab_workflow_run");
        var one = chatRun("第一问", null, null);
        jdbc.update("UPDATE lab_workflow_run SET status='SUCCEEDED' WHERE id=?", one.id());
        String thread = jdbc.queryForObject("SELECT chat_id::text FROM lab_workflow_run WHERE id=?", String.class, one.id());
        for (String status : List.of("FAILED", "STOPPED", "UNKNOWN")) {
            var next = chatRun("下一问", thread, one.id().toString());
            assertThat(jdbc.queryForObject("SELECT chat_turn FROM lab_workflow_run WHERE id=?", Integer.class, next.id())).isEqualTo(2);
            jdbc.update("UPDATE lab_workflow_run SET status=? WHERE id=?", status, next.id());
        }
        assertThatThrownBy(() -> chatRun("结果未知不能续写", thread, one.id().toString())).hasMessageContaining("会话");
    }

    private WorkflowRun chatRun(String question, String thread, String parent) {
        var request = com.agent.training.lab.common.runtime.WorkflowRunRequest.builder().inputs(Map.of("query", question))
                .query(question).conversationId(thread).parentMessageId(parent).build();
        var payload = new com.agent.training.lab.common.runtime.WorkflowRunQueueStore.Payload(
                "chat", request, prepared.bindings());
        return new org.springframework.transaction.support.TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(jdbc.getDataSource())).execute(tx -> {
            var run = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO lab_workflow_run (id,progress_id,user_id,task_id,task_version_id,mode,request_id,
                         request_hash,graph_revision,graph_data,status,reconcile_at)
                    SELECT ?,id,user_id,task_id,task_version_id,mode,gen_random_uuid(),'chat',graph_revision,graph_data,
                           'RUNNING',now()+interval '180 seconds' FROM student_workflow
                    """, run);
            return runs.freeze(runs.find(run, user, "experiment"), payload);
        });
    }

    @AfterEach
    void close() {
        engine.close();
        if (worker != null) worker.close();
        if (admin != null) admin.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void committedAnswerSurvivesProcessLossWithOneAuditAndNoRepeatedModelCall() throws Exception {
        var initial = store.claim();
        assertThat(store.claim()).isNull();
        crash(initial, true);
        jdbc.update("UPDATE student_workflow SET graph_data='{}'");
        expire();
        var next = store.claim();
        assertThat(next.token()).isNotEqualTo(initial.token());
        assertThatThrownBy(() -> store.unknown(initial)).isInstanceOf(StudentRunStore.LeaseLost.class);
        worker.execute(next);
        var result = runs.find(id, user, "experiment");
        assertThat(result.status()).isEqualTo(WorkflowRun.Status.SUCCEEDED);
        var terminal = json.readTree(result.terminalEvent()).path("data");
        assertThat(terminal.at("/outputs/answer").asText()).isEqualTo("第一次答案");
        assertThat(terminal.path("restored_nodes").asInt()).isEqualTo(2);
        assertThat(terminal.path("total_tokens").asLong()).isEqualTo(9);
        var audit = json.readTree(jdbc.queryForObject("SELECT audit_payload::text FROM lab_workflow_run", String.class));
        var summary = audit.at("/parsedLogs/summary");
        assertThat(summary.path("engine").asText()).isEqualTo("JAVA_DAG_V1");
        assertThat(summary.path("restored_nodes").asInt()).isEqualTo(2);
        assertThat(summary.path("attempt").asInt()).isEqualTo(terminal.path("attempt").asInt());
        assertThat(summary.path("total_tokens").asLong()).isEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_run_queue_event", Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT audit_payload->'inputs'->>'q' FROM lab_workflow_run", String.class))
                .isEqualTo("第一次输入");
        assertThat(runs.claimAudit(id)).isNotNull();
        assertThat(runs.claimAudit(id)).isNull();
        assertThat(store.claim()).isNull();
        verify(nodes, times(1)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }

    @Test
    void inFlightModelIsUnknownEvenWithStopRequestedAndLateWriterCannotCommit() {
        var initial = store.claim();
        crash(initial, false);
        runs.requestStop(id);
        expire();
        var next = store.claim();
        assertThatThrownBy(() -> worker.execute(initial)).isInstanceOf(StudentRunStore.LeaseLost.class);
        worker.execute(next);
        assertThat(runs.find(id, user, "experiment").status()).isEqualTo(WorkflowRun.Status.UNKNOWN);
        assertThat(runs.find(id, user, "experiment").stopRequested()).isTrue();
        assertThat(store.claim()).isNull();
        verify(nodes, times(1)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }

    @Test
    void concurrentClaimHasOneWinnerAndStopBeforeDispatchSkipsTheModel() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(store::claim);
            var second = pool.submit(store::claim);
            var a = first.get(5, TimeUnit.SECONDS);
            var b = second.get(5, TimeUnit.SECONDS);
            assertThat((a == null) ^ (b == null)).isTrue();
            runs.requestStop(id);
            worker.execute(a == null ? b : a);
            assertThat(runs.find(id, user, "experiment").status()).isEqualTo(WorkflowRun.Status.STOPPED);
            verifyNoInteractions(nodes);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void resourceRevisionChangedDuringWaitPreventsCalls() {
        when(models.resolveChat("p", "m")).thenReturn(new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "m", 3L));
        worker.execute(store.claim());
        assertThat(runs.find(id, user, "experiment").status()).isEqualTo(WorkflowRun.Status.FAILED);
        verifyNoInteractions(nodes);
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void restartAfterWorkerJvmWasKilled(boolean committed, @TempDir Path temp) throws Exception {
        // 只终止测试自行启动的子 JVM。调用计数保存在同一隔离 schema，中断和恢复不共享内存。
        jdbc.execute("CREATE TABLE it_invocations (at timestamptz DEFAULT now())");
        var args = temp.resolve("worker.args");
        var signal = temp.resolve("checkpoint");
        var log = temp.resolve("worker.log");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        // Windows 的命令行长度有限，类路径通过 Java 参数文件传递，文件中不包含数据库凭据。
        Files.writeString(args, "-cp \"" + classpath.replace('\\', '/') + "\"");
        Process child = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xms16m", "-Xmx96m", "-XX:ActiveProcessorCount=2",
                "@" + args, CrashWorker.class.getName(), schema, signal.toString(), Boolean.toString(committed))
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(40);
            while (!Files.exists(signal) && child.isAlive() && System.nanoTime() < deadline) {
                child.waitFor(100, TimeUnit.MILLISECONDS);
            }
            // 只输出异常类型和栈帧，不能把数据库连接或模型信息带到构建日志中。
            if (!Files.exists(signal)) {
                try (var lines = Files.lines(log, java.nio.charset.Charset.defaultCharset())) {
                    String stack = lines.filter(line -> line.stripLeading().startsWith("at ")
                                    || line.startsWith("Exception in thread") || line.startsWith("Caused by:"))
                            .map(line -> line.split(": ", 2)[0]).limit(16)
                            .collect(java.util.stream.Collectors.joining("\n"));
                    org.junit.jupiter.api.Assertions.fail("子进程未到达检查点，状态 " + (child.isAlive() ? "仍在运行" : child.exitValue()) + "\n" + stack);
                }
            }
        } finally {
            child.destroyForcibly();
            assertThat(child.waitFor(10, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM it_invocations", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM lab_run_queue_event WHERE dag_node_id='m' AND event_type='node_finished'
                """, Integer.class)).isEqualTo(committed ? 1 : 0);
        expire();
        worker.execute(store.claim());
        var result = runs.find(id, user, "experiment");
        assertThat(result.status()).isEqualTo(committed ? WorkflowRun.Status.SUCCEEDED : WorkflowRun.Status.UNKNOWN);
        if (committed) {
            assertThat(json.readTree(result.terminalEvent()).at("/data/outputs/answer").asText()).isEqualTo("child");
            assertThat(runs.claimAudit(id)).isNotNull();
        } else {
            assertThat(result.terminalEvent()).isNull();
            assertThat(runs.claimAudit(id)).isNull();
        }
        assertThat(store.claim()).isNull();
        verifyNoInteractions(nodes);
    }

    /** 用与服务相同的 Worker 和 SQL，仅在模型节点写入前或写入后挂起。 */
    public static final class CrashWorker {
        // 进程中断测试只需要固定接口回应。避免在第二个 JVM 中额外启动 Mockito 动态挂载进程。
        private static <T> T fixture(Class<T> type, java.lang.reflect.InvocationHandler calls) {
            return type.cast(java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, calls));
        }

        public static void main(String[] args) throws Exception {
            if (!args[0].matches("student_dag_[a-f0-9]{32}")) throw new IllegalArgumentException();
            var db = database();
            db.setCurrentSchema(args[0]);
            var jdbc = new JdbcTemplate(db);
            var json = new ObjectMapper();
            var runs = new WorkflowRunStore(jdbc, json, 180);
            var settings = new WorkflowRunQueueProperties();
            var store = new StudentRunStore(jdbc, json, runs, settings) {
                @Override
                public void append(Claim claim, Event event) {
                    if (!"m".equals(event.node()) || !"node_finished".equals(event.type())) {
                        super.append(claim, event);
                        return;
                    }
                    if (Boolean.parseBoolean(args[2])) super.append(claim, event);
                    try {
                        Files.createFile(Path.of(args[1]));
                        // 若测试进程本身退出，标准输入关闭，子 JVM 也会自行结束。
                        System.in.read();
                    } catch (java.io.IOException error) {
                        throw new IllegalStateException(error);
                    }
                    throw new LeaseLost();
                }
            };
            var claim = store.claim();
            var models = fixture(PlatformModelClient.class, (client, method, values) -> {
                if (!method.getName().equals("resolveChat") || !"p".equals(values[0]) || !"m".equals(values[1])) {
                    throw new AssertionError("非预期模型调用");
                }
                return claim.bindings().models().get("m");
            });
            var nodes = fixture(NodeCapabilities.class, (client, method, values) -> {
                if (!method.getName().equals("complete")) throw new AssertionError("非预期节点调用");
                jdbc.update("INSERT INTO it_invocations DEFAULT VALUES");
                return new NodeCapabilities.Completion("child", 7L, 2L);
            });
            var knowledge = fixture(KnowledgeAccessClient.class, (client, method, values) -> {
                throw new AssertionError("该测试图不访问知识库");
            });
            try (var engine = new StudentWorkflowEngine(json, models, knowledge,
                    new WorkflowResourceAuthorization(knowledge), nodes)) {
                new StudentRunWorker(store, engine, json, settings, new io.micrometer.core.instrument.simple.SimpleMeterRegistry())
                        .execute(claim);
            }
        }
    }

    @Test
    void replayOfSecondLoopRoundRestoresTheFirstTwoCallsByInstanceKey() throws Exception {
        String graph = """
                {"nodes":[
                  {"id":"s","data":{"type":"start","variables":[]}},
                  {"id":"count","data":{"type":"loop","loop_count":3,"loop_variables":[
                       {"label":"value","value_type":"constant","value":"","var_type":"string"}]}},
                  {"id":"open","parentId":"count","data":{"type":"loop-start"}},
                  {"id":"m","parentId":"count","data":{"type":"llm","model":{"provider":"p","name":"m","mode":"chat"},
                         "prompt_template":[{"role":"user","text":"{{#count.index#}}"}]}},
                  {"id":"save","parentId":"count","data":{"type":"assigner","items":[
                      {"variable_selector":["count","value"],"operation":"set","input_type":"variable","value":["m","text"]}]}},
                  {"id":"z","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["count","value"]}]}}],
                 "edges":[{"source":"s","target":"count"},{"source":"count","target":"z"},
                          {"source":"open","target":"m"},{"source":"m","target":"save"}]}
                """;
        freeze(graph);
        when(nodes.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenAnswer(invocation -> new NodeCapabilities.Completion(
                invocation.<java.util.List<NodeCapabilities.Message>>getArgument(2).get(0).content(), 3L, 1L));
        crash(store.claim(), true, "m@1");
        expire();
        worker.execute(store.claim());
        var result = runs.find(id, user, "experiment");
        assertThat(result.status()).isEqualTo(WorkflowRun.Status.SUCCEEDED);
        var terminal = json.readTree(result.terminalEvent()).path("data");
        assertThat(terminal.at("/outputs/answer").asText()).isEqualTo("2");
        assertThat(terminal.path("total_tokens").asLong()).isEqualTo(12);
        assertThat(jdbc.queryForObject("""
                SELECT count(DISTINCT data::jsonb#>>'{data,execution_metadata,loop_index}') FROM lab_run_queue_event
                WHERE event_type='node_finished' AND data::jsonb#>>'{data,node_id}'='m'
                """, Integer.class)).isEqualTo(3);
        verify(nodes, times(3)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void agentResumesAfterAnObservationButNeverResendsAnUnconfirmedDecision(boolean committed) throws Exception {
        freeze(StudentFlowTest.AGENT);
        when(nodes.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any()))
                .thenReturn(new NodeCapabilities.Completion(StudentFlowTest.CALCULATE, 3L, 1L))
                .thenReturn(new NodeCapabilities.Completion(StudentFlowTest.FINAL, 4L, 2L));
        crash(store.claim(), committed, committed ? "m:tool:1" : "m:model:1");
        expire();
        worker.execute(store.claim());
        var result = runs.find(id, user, "experiment");
        if (committed) {
            assertThat(result.status()).isEqualTo(WorkflowRun.Status.SUCCEEDED);
            var terminal = json.readTree(result.terminalEvent()).path("data");
            assertThat(terminal.at("/outputs/answer").asText()).isEqualTo("答案是 42");
            assertThat(terminal.path("total_tokens").asLong()).isEqualTo(10);
        } else {
            assertThat(result.status()).isEqualTo(WorkflowRun.Status.UNKNOWN);
        }
        verify(nodes, times(committed ? 2 : 1)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"code", "tool", "agent"})
    void lossAfterDispatchBeforeResultDoesNotRepeatRemoteOperations(String kind) throws Exception {
        var graph = json.readTree(StudentFlowTest.AGENT.replace("math.calculate", "mcp.catalog"));
        if (!kind.equals("agent")) {
            var middle = (com.fasterxml.jackson.databind.node.ObjectNode) graph.at("/nodes/1");
            middle.set("data", json.readTree(kind.equals("tool") ? """
                    {"type":"tool","tool":"mcp.catalog","arguments":{"keyword":"章节"}}
                    """ : """
                    {"type":"code","language":"python3","code":"def main(inputs): pass","variables":[],
                     "outputs":[{"name":"text","type":"string"}]}
                    """));
        }
        jdbc.update("UPDATE lab_workflow_run SET graph_data=?::jsonb WHERE id=?", graph.toString(), id);
        var claim = store.claim();
        var journal = new StudentNodeJournal(store, claim, WorkflowCompiler.compile(graph), json);
        journal.start();
        if (kind.equals("agent")) {
            var decision = phase("model");
            journal.begin(decision, "decision");
            journal.commit(decision, "decision", new WorkflowDag.Trace(WorkflowDag.Status.EXECUTED, 1),
                    json.readTree("""
                        {"action":{"type":"tool","name":"mcp.catalog","arguments":{"keyword":"章节"}}}
                        """));
            journal.begin(phase("tool"), "tool");
        } else {
            journal.begin(new WorkflowDag.Node("m", "1", List.of(), false, data -> null), "remote");
        }
        assertThat(journal.outcomeUnknown()).isTrue();
        expire();
        worker.execute(store.claim());
        assertThat(runs.find(id, user, "experiment").status()).isEqualTo(WorkflowRun.Status.UNKNOWN);
        verifyNoInteractions(nodes);
    }

    private WorkflowDag.Node phase(String phase) {
        return new WorkflowDag.Node("m:" + phase + ":1", "1", List.of(), false,
                new WorkflowDag.Location("m", null, null, phase, 1), data -> true, data -> null);
    }

    private void freeze(String graph) throws Exception {
        prepared = engine.prepare(user, json.readValue(graph, Map.class), Map.of());
        jdbc.update("UPDATE lab_workflow_run SET graph_data=?::jsonb,dag_input='{}',dag_bindings=?::jsonb WHERE id=?",
                graph, json.writeValueAsString(prepared.bindings()), id);
    }

    private void expire() {
        jdbc.update("UPDATE lab_workflow_run SET dag_lease_until=now()-interval '1 second'");
    }

    private void crash(StudentRunStore.Claim claim, boolean afterCommit) {
        crash(claim, afterCommit, "m");
    }

    private void crash(StudentRunStore.Claim claim, boolean afterCommit, String target) {
        var journal = new StudentNodeJournal(store, claim, prepared.plan(), json);
        journal.start();
        var abrupt = new NodeJournal() {
            public WorkflowDag.Entry begin(WorkflowDag.Node node, String key) { return journal.begin(node, key); }
            public void commit(WorkflowDag.Node node, String key, WorkflowDag.Trace trace, JsonNode output) {
                if (node.id().equals(target) && !afterCommit) throw new IllegalStateException("模拟进程消失");
                journal.commit(node, key, trace, output);
                if (node.id().equals(target)) throw new IllegalStateException("模拟进程消失");
            }
        };
        assertThatThrownBy(() -> engine.execute(user, prepared, claim.run().id().toString(), Duration.ofSeconds(5), abrupt))
                .hasMessageContaining("模拟进程消失");
    }

    private static PGSimpleDataSource database() {
        var dataSource = new PGSimpleDataSource();
        dataSource.setURL(System.getenv("LAB_RUN_TEST_JDBC_URL"));
        dataSource.setUser("postgres");
        dataSource.setPassword(System.getenv("LAB_RUN_TEST_DB_PASSWORD"));
        return dataSource;
    }

    private WorkflowRun replay(UUID source, String input) {
        return replay(source, Map.of("q", input));
    }

    private WorkflowRun replay(UUID source, Map<String, ?> inputs) {
        var request = com.agent.training.lab.common.runtime.WorkflowRunRequest.builder()
                .inputs(inputs).baseRunId(source).build();
        var payload = new com.agent.training.lab.common.runtime.WorkflowRunQueueStore.Payload(
                "workflow", request, prepared.bindings());
        return new org.springframework.transaction.support.TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(jdbc.getDataSource())).execute(tx -> {
            var run = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO lab_workflow_run (id,progress_id,user_id,task_id,task_version_id,mode,request_id,
                        request_hash,graph_revision,graph_data,status,reconcile_at)
                    SELECT ?,id,user_id,task_id,task_version_id,mode,gen_random_uuid(),'reuse',graph_revision,graph_data,
                            'RUNNING',now()+interval '180 seconds' FROM student_workflow
                    """, run);
            return runs.freeze(runs.find(run, user, "experiment"), payload);
        });
    }

    @Test
    void replayReusesTheSameSampleAfterLayoutEditButInvalidatesChangedInputs() throws Exception {
        worker.execute(store.claim());
        jdbc.update("UPDATE student_workflow SET graph_data=jsonb_set(graph_data,'{nodes,1,data,title}',to_jsonb('重命名'::text))");
        var next = replay(id, "第一次输入");
        worker.execute(store.claim());
        var terminal = json.readTree(runs.find(next.id(), user, "experiment").terminalEvent()).path("data");
        assertThat(terminal.path("reused_nodes").asInt()).isEqualTo(3);
        assertThat(terminal.path("total_tokens").asInt(-1)).isZero();
        assertThat(terminal.at("/outputs/answer").asText()).isEqualTo("第一次答案");
        assertThat(terminal.path("restored_nodes").asInt()).isZero();
        verify(nodes, times(1)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
        var changed = replay(next.id(), "改过的问题");
        worker.execute(store.claim());
        var full = json.readTree(runs.find(changed.id(), user, "experiment").terminalEvent()).path("data");
        assertThat(full.path("reused_nodes").asInt(-1)).isZero();
        assertThat(full.path("total_tokens").asInt()).isEqualTo(9);
        verify(nodes, times(2)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }

    @Test
    void replayRejectsForeignIncompleteExpiredAndResetSources() {
        assertThatThrownBy(() -> replay(UUID.randomUUID(), "X")).hasMessageContaining("基线");
        assertThatThrownBy(() -> replay(id, "X")).hasMessageContaining("基线");
        worker.execute(store.claim());
        jdbc.update("UPDATE lab_workflow_run SET user_id=gen_random_uuid() WHERE id=?", id);
        assertThatThrownBy(() -> replay(id, "X")).hasMessageContaining("基线");
        jdbc.update("UPDATE lab_workflow_run SET user_id=?,finished_at=now()-interval '61 minutes' WHERE id=?", user, id);
        assertThatThrownBy(() -> replay(id, "X")).hasMessageContaining("基线");
        jdbc.update("UPDATE lab_workflow_run SET finished_at=now() WHERE id=?", id);
        jdbc.update("UPDATE student_workflow SET replay_floor=graph_revision+1, graph_revision=graph_revision+1");
        assertThatThrownBy(() -> replay(id, "X")).hasMessageContaining("基线");
    }

    private void initial(String graph, Map<String, ?> inputs) throws Exception {
        var parsed = json.readValue(graph, Map.class);
        prepared = engine.prepare(user, parsed, inputs);
        jdbc.update("UPDATE student_workflow SET graph_data=?::jsonb", graph);
        jdbc.update("""
                UPDATE lab_workflow_run SET graph_data=?::jsonb,dag_input=?::jsonb,dag_bindings=?::jsonb,
                    graph_revision=(SELECT graph_revision FROM student_workflow)
                WHERE id=?
                """, graph, json.writeValueAsString(inputs), json.writeValueAsString(prepared.bindings()), id);
        worker.execute(store.claim());
        assertThat(runs.find(id, user, "experiment").status()).isEqualTo(WorkflowRun.Status.SUCCEEDED);
    }

    private JsonNode terminal(WorkflowRun run) throws Exception {
        worker.execute(store.claim());
        var completed = runs.find(run.id(), user, "experiment");
        assertThat(completed.status()).isEqualTo(WorkflowRun.Status.SUCCEEDED);
        return json.readTree(completed.terminalEvent()).path("data");
    }

    @Test
    void branchSwitchAndResourceRevisionInvalidateConsumersEvenWithIdenticalAnswer() throws Exception {
        String graph = StudentFlowTest.BRANCH.replace("\"name\":\"model\"", "\"name\":\"m\"");
        initial(graph, Map.of("n", 0));
        var same = terminal(replay(id, Map.of("n", 0)));
        assertThat(same.path("reused_nodes").asInt()).isEqualTo(5);
        var next = terminal(replay(id, Map.of("n", 12)));
        assertThat(next.at("/outputs/answer").textValue()).isEqualTo("大");
        assertThat(next.path("reused_nodes").asInt(-1)).isZero();
        verify(nodes).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
        when(models.resolveChat("p", "m")).thenReturn(new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "m", 3L));
        prepared = engine.prepare(user, json.readValue(graph, Map.class), Map.of("n", 0));
        var changed = terminal(replay(id, Map.of("n", 0)));
        assertThat(changed.path("reused_nodes").asInt()).isEqualTo(2);
        verify(nodes, times(2)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }

    @Test
    void iterationUsesInstanceKeysAndInvalidatesAllRoundsOnBodyEdit() throws Exception {
        var inputs = Map.of("q", "一,二,三");
        initial(StudentFlowTest.ITEMS, inputs);
        var unchanged = terminal(replay(id, inputs));
        assertThat(unchanged.at("/outputs/answer").textValue()).isEqualTo("0.一|1.二|2.三");
        assertThat(unchanged.path("reused_nodes").asInt()).isEqualTo(8);
        jdbc.update("UPDATE student_workflow SET graph_data=?::jsonb", StudentFlowTest.ITEMS.replace("{{i}}.", "#{{i}}."));
        var changed = terminal(replay(id, inputs));
        assertThat(changed.path("reused_nodes").asInt()).isEqualTo(2);
        assertThat(changed.at("/outputs/answer").textValue()).isEqualTo("#0.一|#1.二|#2.三");
    }

    @Test
    void agentAndItsDescendantsAreNeverCrossRunCheckpoints() throws Exception {
        when(nodes.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenReturn(new NodeCapabilities.Completion(StudentFlowTest.FINAL, 4L, 2L));
        initial(StudentFlowTest.AGENT, Map.of());
        var trial = terminal(replay(id, Map.of()));
        assertThat(trial.path("reused_nodes").asInt()).isOne();
        assertThat(trial.path("total_tokens").asInt()).isEqualTo(6);
        verify(nodes, times(2)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }

    @Test
    void committedReuseSurvivesWorkerRestartWithoutDoubleCharging() throws Exception {
        worker.execute(store.claim());
        var next = replay(id, "第一次输入");
        var claim = store.claim();
        var journal = new StudentNodeJournal(store, claim, prepared.plan(), json);
        journal.start();
        engine.execute(user, prepared, next.id().toString(), Duration.ofSeconds(5), journal);
        expire();
        var done = terminal(next);
        assertThat(done.path("reused_nodes").asInt()).isEqualTo(3);
        assertThat(done.path("restored_nodes").asInt()).isEqualTo(3);
        assertThat(done.path("total_tokens").asInt(-1)).isZero();
        verify(nodes).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }

    @Test void pairedEditAndRecovery() throws Exception {
        String graph = """
                {"nodes":[
                  {"id":"s","data":{"type":"start","variables":[{"type":"text-input","variable":"q"}]}},
                  {"id":"m","data":{"type":"llm","model":{"provider":"p","name":"m","mode":"chat"},
                     "prompt_template":[{"role":"user","text":"提取：{{#s.q#}}"}]}},
                  {"id":"b","data":{"type":"llm","model":{"provider":"p","name":"m","mode":"chat"},
                     "prompt_template":[{"role":"user","text":"摘要：{{#m.text#}}"}]}},
                  {"id":"z","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["b","text"]}]}}],
                  "edges":[{"source":"s","target":"m"},{"source":"m","target":"b"},{"source":"b","target":"z"}]}
                """;
        var input = Map.of("q", "冻结样本");
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        int pairs = Integer.getInteger("agent.study.pairs", 1);
        when(nodes.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenAnswer(invocation -> {
            calls.incrementAndGet();
            if (pairs > 1) Thread.sleep(25);
            var prompt = invocation.<List<NodeCapabilities.Message>>getArgument(2).get(0).content();
            return new NodeCapabilities.Completion("完成(" + prompt + ")", 7L, 2L);
        });
        initial(graph, input);
        String changed = graph.replace("摘要：", "简写：");
        jdbc.update("UPDATE student_workflow SET graph_data=?::jsonb", changed);
        prepared = engine.prepare(user, json.readValue(changed, Map.class), input);
        var results = json.createArrayNode();
        for (int i = pairs == 1 ? 0 : -1; i < pairs; i++) {
            var sample = json.createObjectNode();
            for (var mode : i % 2 == 0 ? List.of("full", "incremental", "restart", "restore")
                    : List.of("restore", "restart", "incremental", "full")) {
                calls.set(0);
                var run = replay(mode.equals("incremental") ? id : null, input);
                long begin = System.nanoTime();
                int wastedTokens = 0;
                if (mode.equals("restart") || mode.equals("restore")) {
                    crash(store.claim(), true);
                    assertThat(calls).hasValue(1);
                    if (mode.equals("restart")) {
                        // 对照仅在替身环境主动放弃已提交的样本并创建新运行。正式系统不重放未知请求。
                        jdbc.update("UPDATE lab_workflow_run SET status='FAILED',finished_at=now() WHERE id=?", run.id());
                        wastedTokens = 9;
                        run = replay(null, input);
                    } else {
                        expire();
                    }
                }
                var data = terminal(run);
                var elapsed = TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - begin);
                assertThat(data.at("/outputs/answer").textValue()).isEqualTo("完成(简写：完成(提取：冻结样本))");
                int count = mode.equals("incremental") ? 1 : mode.equals("restart") ? 3 : 2;
                assertThat(calls).hasValue(count);
                assertThat(data.path("total_tokens").asInt() + wastedTokens).isEqualTo(9 * count);
                sample.putObject(mode).put("elapsedUs", elapsed).put("modelCalls", calls.get())
                        .put("reportedTokens", 9 * count).put("restored", data.path("restored_nodes").asInt())
                        .put("reused", data.path("reused_nodes").asInt());
            }
            if (i >= 0) results.add(sample);
        }
        if (pairs > 1) {
            var output = Path.of(System.getenv().getOrDefault("AGENT_STUDY_DIR", "target"), "edit-recovery.json");
            json.writerWithDefaultPrettyPrinter().writeValue(output.toFile(), results);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void localObservationReadsResumeWithoutAnotherToolOrDecision(boolean committed) throws Exception {
        freeze(StudentFlowTest.LIMITED);
        when(nodes.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any()))
                .thenReturn(new NodeCapabilities.Completion(StudentFlowTest.TRIM, 4L, 2L))
                .thenReturn(new NodeCapabilities.Completion(StudentFlowTest.READ, 6L, 2L))
                .thenAnswer(inv -> {
                    var messages = inv.<java.util.List<NodeCapabilities.Message>>getArgument(2);
                    assertThat(messages.get(messages.size() - 1).content()).contains("尾部标记42");
                    return new NodeCapabilities.Completion(StudentFlowTest.FINAL, 7L, 3L);
                });
        crash(store.claim(), committed, "m:tool:2");
        expire();
        worker.execute(store.claim());
        var result = runs.find(id, user, "experiment");
        assertThat(result.status()).isEqualTo(WorkflowRun.Status.SUCCEEDED);
        var terminal = json.readTree(result.terminalEvent()).path("data");
        assertThat(terminal.path("total_tokens").asLong()).isEqualTo(24);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM lab_run_queue_event
                WHERE event_type='node_finished' AND data::jsonb#>>'{data,execution_metadata,observation_read}'='true'
                AND data::jsonb#>>'{data,execution_metadata,external}'='false'
                AND data::jsonb#>>'{data,outputs,text}'='尾部标记42'
                """, Integer.class)).isEqualTo(1);
        verify(nodes, times(3)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }
}
