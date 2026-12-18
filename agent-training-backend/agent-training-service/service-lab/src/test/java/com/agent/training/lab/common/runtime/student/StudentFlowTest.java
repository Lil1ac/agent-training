package com.agent.training.lab.common.runtime.student;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.dag.NodeJournal;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudentFlowTest {
    private final ObjectMapper json = new ObjectMapper();
    private final PlatformModelClient models = mock(PlatformModelClient.class);
    private final NodeCapabilities calls = mock(NodeCapabilities.class);
    private final StudentWorkflowEngine engine = new StudentWorkflowEngine(json, models,
            mock(KnowledgeAccessClient.class), mock(WorkflowResourceAuthorization.class), calls);
    private final UUID actor = UUID.randomUUID();

    @Test void attachmentRefIsResolvedOnceBeforeAdmissionAndFrozenForReplay() throws Exception {
        var task = UUID.randomUUID();
        var id = UUID.randomUUID();
        Map<String,Object> graph = json.readValue("""
                {"nodes":[{"id":"s","data":{"type":"start","variables":[{"variable":"file","type":"file","max_length":1,"required":true}]}},
                {"id":"e","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["s","file"]}]}}],
                "edges":[{"source":"s","target":"e"}]}
                """, new TypeReference<>() {});
        var inputs = new java.util.LinkedHashMap<String,Object>();
        when(calls.attachment(actor, task, id)).thenReturn("附件原文");
        inputs.put("file", Map.of("attachmentId", id.toString()));
        var admission = engine.prepareAdmission(actor, task, graph, inputs, false);
        assertThat(inputs).containsEntry("file", "附件原文");
        assertThat(engine.prepare(actor, graph, inputs).inputs()).isEqualTo(admission.inputs());
        verify(calls).attachment(actor, task, id);
        assertThatThrownBy(() -> engine.prepareAdmission(actor, task, graph, inputs, false))
                .isInstanceOf(IllegalArgumentException.class);
        inputs.put("file", Map.of("url", "https://example.com", "attachmentId", id.toString()));
        assertThatThrownBy(() -> engine.prepareAdmission(actor, task, graph, inputs, false))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoMoreInteractions(calls);
    }

    @AfterEach
    void shutdown() { engine.close(); }

    private StudentWorkflowEngine.Prepared prepare(String graph, Map<String, ?> inputs) throws Exception {
        return engine.prepare(actor, json.readValue(graph, new TypeReference<>() {}), inputs);
    }

    private WorkflowDag.Result run(String graph, Map<String, ?> inputs) throws Exception {
        return engine.execute(actor, prepare(graph, inputs), "run", Duration.ofSeconds(5), NodeJournal.NONE);
    }

    static final String BRANCH = """
            {"flowVersion":"training.flow/1","nodes":[
              {"id":"s","data":{"type":"start","variables":[{"variable":"n","type":"number"}]}},
              {"id":"check","data":{"type":"if-else","cases":[
                {"case_id":"true","logical_operator":"and","conditions":[
                  {"variable_selector":["s","n"],"comparison_operator":"≥","value":"10"}]},
                {"case_id":"middle","logical_operator":"or","conditions":[
                  {"variable_selector":["s","n"],"comparison_operator":">","value":"0"}]}]}},
              {"id":"a","data":{"type":"template-transform","variables":[],"template":"大"}},
              {"id":"b","data":{"type":"template-transform","variables":[],"template":"中"}},
              {"id":"c","data":{"type":"llm","model":{"provider":"p","name":"model","mode":"chat"},
                "prompt_template":[{"role":"user","text":"{{#s.n#}}"}]}},
              {"id":"merge","data":{"type":"variable-aggregator","output_type":"string",
                "variables":[["a","output"],["b","output"],["c","text"]]}},
              {"id":"end","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["merge","output"]}]}}],
             "edges":[{"source":"s","target":"check"},
              {"source":"check","port":"true","target":"a"},{"source":"check","port":"middle","target":"b"},
              {"source":"check","port":"false","target":"c"},{"source":"a","target":"merge"},
              {"source":"b","target":"merge"},{"source":"c","target":"merge"},{"source":"merge","target":"end"}]}
            """;

    @Test
    void firstMatchOnlyAndInactiveModelWithNonAdjacentInputNeverRuns() throws Exception {
        when(models.resolveChat("p", "model")).thenReturn(
                new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "model", 1L));
        var hit = run(BRANCH, Map.of("n", 10));
        assertThat(hit.output("end").path("answer").asText()).isEqualTo("大");
        assertThat(hit.nodes().get("b").status().name()).isEqualTo("SKIPPED");
        assertThat(hit.output("c")).isNull();
        assertThat(run(BRANCH, Map.of("n", 1)).output("end").path("answer").asText()).isEqualTo("中");
        verifyNoInteractions(calls);
        when(calls.complete(eq(actor), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenReturn(new NodeCapabilities.Completion("小", 1L, 1L));
        assertThat(run(BRANCH, Map.of("n", 0)).output("end").path("answer").asText()).isEqualTo("小");
        verify(calls).complete(eq(actor), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }

    @Test
    void rejectsMissingPortsInvalidTypesAndReferencesThatAreAbsentOnSomeRoutes() {
        for (var graph : new String[]{
                BRANCH.replace("training.flow/1", "training.flow/2"),
                BRANCH.replace("\"port\":\"false\"", "\"port\":\"other\""),
                BRANCH.replace("\"port\":\"false\"", "\"port\":\"false\",\"sourceHandle\":\"true\""),
                BRANCH.replace("\"case_id\":\"middle\"", "\"case_id\":\"true\""),
                BRANCH.replace("\"≥\"", "\"contains\""),
                BRANCH.replace("\"10\"", "\"x\""),
                BRANCH.replace(",[\"c\",\"text\"]", ""),
                BRANCH.replace("[\"merge\",\"output\"]", "[\"a\",\"output\"]")
        }) {
            assertThatThrownBy(() -> prepare(graph, Map.of("n", 1))).isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(models, calls);
    }

    static final String ITEMS = """
            {"nodes":[
              {"id":"s","data":{"type":"start","variables":[{"variable":"q","type":"paragraph"}]}},
              {"id":"split","data":{"type":"tool","tool":"text.split","arguments":{"text":{"ref":["s","q"]},"separator":","}}},
              {"id":"each","data":{"type":"iteration","iterator_selector":["split","items"],"start_node_id":"enter",
                "output_selector":["label","output"],"is_parallel":true,"parallel_nums":2,"limit":4}},
              {"id":"enter","parentId":"each","data":{"type":"iteration-start"}},
              {"id":"label","parentId":"each","data":{"type":"template-transform",
                "variables":[{"variable":"i","value_selector":["each","index"]},{"variable":"v","value_selector":["each","item"]}],
                "template":"{{i}}.{{v}}"}},
              {"id":"join","data":{"type":"tool","tool":"text.join","arguments":{"items":{"ref":["each","output"]},"separator":"|"}}},
              {"id":"end","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["join","text"]}]}}],
             "edges":[{"source":"s","target":"split"},{"source":"split","target":"each"},{"source":"enter","target":"label"},
                      {"source":"each","target":"join"},{"source":"join","target":"end"}]}
            """;

    @Test
    void toolsUseTypedInputsAndIterationMaintainsOrderIncludingTheEmptyArray() throws Exception {
        var result = run(ITEMS, Map.of("q", "乙,甲,丙"));
        assertThat(result.output("end").path("answer").textValue()).isEqualTo("0.乙|1.甲|2.丙");
        assertThat(run(ITEMS, Map.of()).output("each").path("output")).isEmpty();
        assertThat(run(ITEMS, Map.of("q", "1,2,3,4,5")).output("end")).isNull();
        verifyNoInteractions(models, calls);
    }

    private static final String LOOP = """
            {"nodes":[
              {"id":"s","data":{"type":"start","variables":[]}},
              {"id":"count","data":{"type":"loop","loop_count":6,"start_node_id":"open",
                "loop_variables":[{"label":"n","var_type":"number","value_type":"constant","value":"0"}],
                "break_conditions":[{"variable_selector":["count","n"],"comparison_operator":">=","value":"3"}]}},
              {"id":"open","parentId":"count","data":{"type":"loop-start"}},
              {"id":"inc","parentId":"count","data":{"type":"assigner","items":[
                  {"variable_selector":["count","n"],"input_type":"constant","operation":"+=","value":"1"}]}},
              {"id":"end","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["count","n"]}]}}],
             "edges":[{"source":"s","target":"count"},{"source":"open","target":"inc"},{"source":"count","target":"end"}]}
            """;

    @Test
    void loopChecksTheCommittedStateAndStopsAtTheFirstSatisfiedRoundOrCap() throws Exception {
        var result = run(LOOP, Map.of());
        assertThat(result.output("end").path("answer").asInt()).isEqualTo(3);
        assertThat(result.output("count").path("loop_round").asInt()).isEqualTo(3);
        assertThat(result.output("count").path("exit").asText()).isEqualTo("condition");
        var capped = run(LOOP.replace("\"loop_count\":6", "\"loop_count\":2"), Map.of());
        assertThat(capped.output("end").path("answer").asInt()).isEqualTo(2);
        assertThat(capped.output("count").path("exit").asText()).isEqualTo("limit");
    }

    @Test
    void rejectsIllegalScopeEdgesOversizedPlansAndUndeclaredToolsBeforeExecution() {
        for (var graph : new String[]{
                ITEMS.replace("\"parentId\":\"each\"", "\"parentId\":\"other\""),
                ITEMS.replace("\"source\":\"enter\"", "\"source\":\"split\""),
                ITEMS.replace("[\"each\",\"output\"]", "[\"label\",\"output\"]"),
                ITEMS.replace("text.split", "shell"),
                ITEMS.replace("\"separator\":\",\"", "\"unexpected\":true,\"separator\":\",\""),
                ITEMS.replace("[\"s\",\"q\"]", "[\"each\",\"index\"]"),
                ITEMS.replace("\"limit\":4", "\"limit\":500"),
                LOOP.replace("\"loop_count\":6", "\"loop_count\":0"),
                LOOP.replace("\"value\":\"1\"", "\"value\":\"xx\"")
        }) {
            assertThatThrownBy(() -> prepare(graph, Map.of())).isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(models, calls);
    }

    @Test
    void twoSlotsFinishOutOfOrderWithoutReadingOtherItemsOrChangingResultOrder() throws Exception {
        var graph = json.readTree(ITEMS);
        var data = (com.fasterxml.jackson.databind.node.ObjectNode) graph.at("/nodes/4/data");
        data.removeAll().put("type", "llm");
        data.putObject("model").put("provider", "p").put("name", "model").put("mode", "chat");
        data.putArray("prompt_template").addObject().put("role", "user").put("text", "{{#each.item#}}/{{#s.q#}}");
        ((com.fasterxml.jackson.databind.node.ArrayNode) graph.at("/nodes/2/data/output_selector")).set(1,
                json.getNodeFactory().textNode("text"));
        when(models.resolveChat("p", "model")).thenReturn(
                new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "model", 1L));
        var second = new java.util.concurrent.CountDownLatch(1);
        var finish = new java.util.concurrent.CopyOnWriteArrayList<String>();
        when(calls.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenAnswer(call -> {
            String message = call.<java.util.List<NodeCapabilities.Message>>getArgument(2).get(0).content();
            if (message.startsWith("慢")) assertThat(second.await(3, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            finish.add(message);
            if (message.startsWith("快")) second.countDown();
            return new NodeCapabilities.Completion(message, 2L, 1L);
        });
        var result = run(graph.toString(), Map.of("q", "慢,快,中"));
        assertThat(finish).containsExactly("快/慢,快,中", "慢/慢,快,中", "中/慢,快,中");
        assertThat(result.output("end").path("answer").asText()).isEqualTo("慢/慢,快,中|快/慢,快,中|中/慢,快,中");
    }

    @Test
    void aConditionalBreakInLoopEndsOnlyThatContainer() throws Exception {
        var graph = LOOP.replace("\"nodes\":[", """
                "nodes":[
                {"id":"stop","parentId":"count","data":{"type":"loop-end"}},
                {"id":"check","parentId":"count","data":{"type":"if-else","cases":[{"case_id":"true",
                   "conditions":[{"variable_selector":["count","n"],"comparison_operator":"=","value":1}]}]}},
                """).replace("{\"source\":\"open\",\"target\":\"inc\"}", """
                {"source":"open","target":"check"},
                {"source":"check","port":"true","target":"stop"},
                {"source":"check","port":"false","target":"inc"}
                """);
        var result = run(graph, Map.of());
        assertThat(result.output("end").path("answer").asInt()).isEqualTo(1);
        assertThat(result.output("count").path("exit").asText()).isEqualTo("break");
        assertThat(result.output("count").path("loop_round").asInt()).isEqualTo(2);
    }

    static final String AGENT = """
            {"nodes":[
              {"id":"s","data":{"type":"start","variables":[]}},
              {"id":"m","data":{"type":"agent","model":{"provider":"p","name":"m","mode":"chat"},
                  "instruction":"根据计算结果回答","query":"六乘七","max_steps":3,"tools":["math.calculate"]}},
              {"id":"z","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["m","text"]}]}}],
             "edges":[{"source":"s","target":"m"},{"source":"m","target":"z"}]}
            """;
    static final String CALCULATE = """
            {"type":"tool","name":"math.calculate","arguments":{"left":6,"op":"*","right":7}}
            """;
    static final String FINAL = """
            {"type":"final","text":"答案是 42"}
            """;

    @Test
    void agentSeesTheCheckedObservationAndStopsWithoutUsingUnusedTurns() throws Exception {
        when(models.resolveChat("p", "m")).thenReturn(
                new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "m", 1L));
        var number = new java.util.concurrent.atomic.AtomicInteger();
        when(calls.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenAnswer(call -> {
            if (number.incrementAndGet() == 1) return new NodeCapabilities.Completion(CALCULATE, 8L, 2L);
            var messages = call.<java.util.List<NodeCapabilities.Message>>getArgument(2);
            assertThat(messages.get(messages.size() - 1).content()).contains("\"value\":42");
            return new NodeCapabilities.Completion(FINAL, 12L, 6L);
        });
        var result = run(AGENT, Map.of());
        assertThat(result.output("z").path("answer").textValue()).isEqualTo("答案是 42");
        assertThat(result.output("m").path("steps").asInt()).isEqualTo(2);
        assertThat(result.output("m").path("tool_calls").asInt()).isEqualTo(1);
        assertThat(number).hasValue(2);
    }

    @Test
    void agentRejectsUnlistedToolsExtraFieldsAndInvalidJsonWithoutRetry() throws Exception {
        when(models.resolveChat("p", "m")).thenReturn(
                new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "m", 1L));
        for (var bad : new String[]{
                "{\"type\":\"tool\",\"name\":\"text.trim\",\"arguments\":{\"text\":\"x\"}}",
                CALCULATE.replace("math.calculate", "http-request"), CALCULATE.replace("6,", "6,\"extra\":0,"),
                FINAL + FINAL, FINAL.replace("\"type\":", "\"type\":\"tool\",\"type\":"), "I don't know"
        }) {
            clearInvocations(calls);
            when(calls.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenReturn(new NodeCapabilities.Completion(bad, 1L, 1L));
            assertThat(run(AGENT, Map.of()).output("z")).isNull();
            verify(calls).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
        }
        clearInvocations(calls);
        when(calls.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenReturn(new NodeCapabilities.Completion(CALCULATE, 1L, 1L));
        assertThat(run(AGENT.replace("\"max_steps\":3", "\"max_steps\":1"), Map.of()).output("z")).isNull();
        verify(calls).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
    }

    static final String LIMITED = AGENT.replace("math.calculate", "text.trim")
            .replace("\"max_steps\":3", "\"max_steps\":4,\"context_bytes\":4096");
    static final String LONG = "🍀".repeat(1300) + "尾部标记42";
    static final String TRIM = """
            {"type":"tool","name":"text.trim","arguments":{"text":"  %s  "}}
            """.formatted(LONG);
    static final String READ = """
            {"type":"read_observation","step":1,"offset":1300}
            """;

    private void agentModel() {
        when(models.resolveChat("p", "m")).thenReturn(
                new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "m", 1L));
    }

    @Test void limitsActualUtf8MessagesButKeepsOriginalEvidenceAndReadsUnicodeByCodePoint() throws Exception {
        agentModel();
        var messages = new java.util.ArrayList<String>();
        var answers = new java.util.ArrayDeque<>(java.util.List.of(TRIM, READ, FINAL));
        when(calls.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenAnswer(inv -> {
            var rows = inv.<java.util.List<NodeCapabilities.Message>>getArgument(2);
            var sent = rows.stream().map(NodeCapabilities.Message::content).collect(java.util.stream.Collectors.joining());
            assertThat(sent.getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSizeLessThanOrEqualTo(4096);
            assertThat(sent).contains("根据计算结果回答", "六乘七");
            messages.add(sent);
            return new NodeCapabilities.Completion(answers.remove(), 10L, 2L);
        });
        var result = run(LIMITED, Map.of());
        assertThat(result.output("z")).isNotNull();
        assertThat(messages).hasSize(3);
        assertThat(messages.get(0)).doesNotContain("read_observation");
        assertThat(messages.get(1)).contains("read_observation", "\"step\":1", "\"length\":1306").doesNotContain("尾部标记");
        // 引擎只告诉模型如何取末页，不能把末尾答案直接放进预览。
        assertThat(messages.get(1)).contains("""
                {"type":"read_observation","step":1,"offset":1050}""");
        assertThat(messages.get(2)).contains("尾部标记42");
        var stats = result.output("m:model:2").path("context");
        assertThat(stats.path("bytes").asInt()).isEqualTo(messages.get(1).getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
        assertThat(stats.path("full_bytes").asInt()).isGreaterThan(10_000);
        assertThat(stats.path("compressed_steps").toString()).isEqualTo("[1]");
        assertThat(result.output("m").path("tool_calls").asInt()).isEqualTo(1);
        assertThat(result.output("m").path("observation_reads").asInt()).isEqualTo(1);
        var proof = AgentEvidence.from(result, "m");
        assertThat(proof.totalTokens()).isEqualTo(36L);
        assertThat(proof.calls()).hasSize(1);
        assertThat(proof.calls().get(0).result().path("text").asText()).isEqualTo(LONG);
    }

    @Test void neverTruncatesAnOversizedGoalOrChargesForAnUnsendablePrompt() throws Exception {
        agentModel();
        var result = run(LIMITED.replace("六乘七", "题".repeat(1600)), Map.of());
        assertThat(result.nodes().get("m:model:1").hint()).contains("上下文");
        verifyNoInteractions(calls);
        for (String invalid : new String[]{"0", "4095", "64001", "4200.1", "\"8192\""}) {
            assertThatThrownBy(() -> prepare(LIMITED.replace("4096", invalid), Map.of()))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test void cannotReadMissingFullFutureOrDuplicateObservationsOrReadOnFinalTurn() throws Exception {
        agentModel();
        for (var sequence : java.util.List.of(
                java.util.List.of(READ), java.util.List.of(TRIM.replace(LONG, "短"), READ.replace("1300", "0")),
                java.util.List.of(TRIM, READ.replace("1300", "-1")), java.util.List.of(TRIM, READ.replace("1300", "1306")),
                java.util.List.of(TRIM, READ.replace(":1,", ":2,")), java.util.List.of(TRIM, READ, READ),
                java.util.List.of(TRIM, READ, READ.replace(":1,", ":2,").replace("1300", "0")),
                java.util.List.of(TRIM, READ, READ.replace("1300", "1"), READ.replace("1300", "2")))) {
            var replies = new java.util.ArrayDeque<>(sequence);
            doAnswer(inv -> new NodeCapabilities.Completion(replies.isEmpty() ? FINAL : replies.remove(), 1L, 1L))
                    .when(calls).complete(any(), any(), any(), any(), any(), any());
            var result = run(LIMITED, Map.of());
            assertThat(result.output("z")).isNull();
            assertThat(replies).isEmpty();
        }
    }

    @Test void chatContextKeepsOnlyWholeRecentPairsAfterAgentEvidence() throws Exception {
        agentModel();
        var prepared = prepare(LIMITED, Map.of());
        var history = java.util.List.of(new Conversation.Pair("最新一轮", "回答"),
                new Conversation.Pair("旧问题", LONG), new Conversation.Pair("旧旧问题", "旧旧回答"));
        var withHistory = new StudentWorkflowEngine.Prepared(prepared.plan(), prepared.inputs(),
                prepared.bindings(), history, prepared.workload());
        when(calls.complete(any(), any(), any(), any(), any(), any())).thenAnswer(inv -> {
            var rows = inv.<java.util.List<NodeCapabilities.Message>>getArgument(2);
            assertThat(rows).extracting(NodeCapabilities.Message::role).containsExactly("system", "user", "assistant", "user");
            assertThat(rows.get(1).content()).isEqualTo("最新一轮");
            assertThat(rows.get(2).content()).isEqualTo("回答");
            assertThat(rows.get(3).content()).isEqualTo("六乘七");
            return new NodeCapabilities.Completion(FINAL, 1L, 1L);
        });
        var result = engine.execute(actor, withHistory, "chat", Duration.ofSeconds(5), NodeJournal.NONE);
        assertThat(result.output("m:model:1").at("/context/history_turns").intValue()).isEqualTo(1);
    }

    @Test void offersObservationReadOnlyWhileACompressedSourceIsAvailable() throws Exception {
        agentModel();
        var shortCall = TRIM.replace(LONG, "短文本");
        for (String call : java.util.List.of(shortCall, TRIM)) {
            var systems = new java.util.ArrayList<String>();
            var answers = new java.util.ArrayDeque<>(java.util.List.of(call, FINAL));
            doAnswer(inv -> {
                var rows = inv.<java.util.List<NodeCapabilities.Message>>getArgument(2);
                systems.add(rows.get(0).content());
                return new NodeCapabilities.Completion(answers.remove(), 1L, 1L);
            }).when(calls).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any());
            // 短结果已在当前消息中。长结果进入末轮时也没有额外的决策机会。
            var graph = call.equals(shortCall) ? LIMITED : LIMITED.replace("\"max_steps\":4", "\"max_steps\":2");
            var result = run(graph, Map.of());
            assertThat(result.output("z")).isNotNull();
            assertThat(systems).hasSize(2).allSatisfy(s -> assertThat(s).doesNotContain("read_observation"));
        }
    }

    @Test void readingTheTailDoesNotOfferTheSamePageAgain() throws Exception {
        agentModel();
        var messages = new java.util.ArrayList<String>();
        var answers = new java.util.ArrayDeque<>(java.util.List.of(TRIM, READ.replace("1300", "1050"), FINAL));
        when(calls.complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), any())).thenAnswer(inv -> {
            var rows = inv.<java.util.List<NodeCapabilities.Message>>getArgument(2);
            messages.add(rows.get(0).content());
            return new NodeCapabilities.Completion(answers.remove(), 1L, 1L);
        });
        assertThat(run(LIMITED, Map.of()).output("z")).isNotNull();
        assertThat(messages.get(1)).contains("\"step\":1,\"offset\":1050");
        assertThat(messages.get(2)).doesNotContain("\"step\":1,\"offset\":1050");
    }
}
