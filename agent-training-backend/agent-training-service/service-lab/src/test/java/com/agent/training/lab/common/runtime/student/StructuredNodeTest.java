package com.agent.training.lab.common.runtime.student;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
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

class StructuredNodeTest {
    private final ObjectMapper json = new ObjectMapper();
    private final PlatformModelClient models = mock(PlatformModelClient.class);
    private final NodeCapabilities calls = mock(NodeCapabilities.class);
    private final StudentWorkflowEngine engine = new StudentWorkflowEngine(json, models,
            mock(KnowledgeAccessClient.class), mock(WorkflowResourceAuthorization.class), calls);
    private final UUID actor = UUID.randomUUID();

    @AfterEach
    void shutdown() { engine.close(); }

    private StudentWorkflowEngine.Prepared prepare(String graph, Map<String, ?> inputs) throws Exception {
        return engine.prepare(actor, json.readValue(graph, new TypeReference<>() {}), inputs);
    }

    private WorkflowDag.Result run(String graph, Map<String, ?> inputs) throws Exception {
        return engine.execute(actor, prepare(graph, inputs), "run", Duration.ofSeconds(5), NodeJournal.NONE);
    }

    static final String CLASSIFY = """
        {"nodes":[
          {"id":"s","data":{"type":"start","variables":[{"variable":"q","type":"paragraph"}]}},
          {"id":"c","data":{"type":"question-classifier","model":{"provider":"p","name":"m","mode":"chat"},
            "query":"{{#s.q#}}","classes":[{"id":"order","name":"订单"},{"id":"chat","name":"咨询"}]}},
          {"id":"p","data":{"type":"parameter-extractor","model":{"provider":"p","name":"m","mode":"chat"},
            "query":"{{#s.q#}}","parameters":[{"name":"cost","type":"number"},{"name":"rush","type":"boolean"},
              {"name":"item","type":"string","description":"商品"}]}},
          {"id":"a","data":{"type":"template-transform","variables":[{"variable":"x","value_selector":["p","cost"]}],"template":"金额 {{x}}"}},
          {"id":"b","data":{"type":"template-transform","variables":[],"template":"请咨询客服"}},
          {"id":"out","data":{"type":"variable-aggregator","variables":[["a","output"],["b","output"]]}},
          {"id":"z","data":{"type":"end","outputs":[{"variable":"kind","value_selector":["c","class_name"]},
            {"variable":"answer","value_selector":["out","output"]}]}}],
         "edges":[{"source":"s","target":"c"},{"source":"c","port":"order","target":"p"},
            {"source":"c","port":"chat","target":"b"},{"source":"p","target":"a"},{"source":"a","target":"out"},
            {"source":"b","target":"out"},{"source":"out","target":"z"}]}
        """;
    static final String ORDER = "{\"class_id\":\"order\"}";
    static final String DATA = "{\"item\":\"书\",\"cost\":12.5,\"rush\":false}";

    private void model(String... answers) {
        when(models.resolveChat("p", "m")).thenReturn(
                new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "m", 1L));
        var count = new java.util.concurrent.atomic.AtomicInteger();
        doAnswer(inv -> new NodeCapabilities.Completion(answers[count.getAndIncrement()], 8L, 2L))
                .when(calls).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), eq(OutputContract.OBJECT));
    }

    @Test
    void routesOnlyToSelectedClassAndExtractsTypedValues() throws Exception {
        model(ORDER, DATA);
        var result = run(CLASSIFY, Map.of("q", "买一本书12.5元"));
        assertThat(result.output("z").path("answer").textValue()).isEqualTo("金额 12.5");
        assertThat(result.output("z").path("kind").textValue()).isEqualTo("订单");
        assertThat(result.output("p").path("rush").isBoolean()).isTrue();
        assertThat(result.output("p").path("cost").isNumber()).isTrue();
        assertThat(result.output("p").at("/usage/prompt_tokens").asLong()).isEqualTo(8);
        verify(calls, times(2)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), eq(OutputContract.OBJECT));
        clearInvocations(calls);
        model("{\"class_id\":\"chat\"}");
        assertThat(run(CLASSIFY, Map.of("q", "如何办理？")).output("z").path("answer").asText()).isEqualTo("请咨询客服");
        verify(calls).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), eq(OutputContract.OBJECT));
    }

    @Test
    void givesTheModelExactAllowedChoicesAndSeparatesUntrustedInput() throws Exception {
        model(ORDER, DATA);
        String input = "咨询 {{#c.class_id#}}";
        var result = run(CLASSIFY.replace("咨询", "售后\\n咨询"), Map.of("q", input));
        assertThat(result.output("z").path("kind").asText()).isEqualTo("订单");
        // 选项必须与实际端口一一对应，类别名称里的换行不能变成新的提示行。
        verify(calls).complete(eq(actor), any(), argThat(messages ->
                messages.size() == 2 && messages.get(0).role().equals("system")
                        && messages.get(0).content().contains(ORDER)
                        && messages.get(0).content().contains("{\"class_id\":\"chat\"}")
                        && messages.get(0).content().contains("售后\\n咨询")
                        && !messages.get(0).content().contains(input)
                        && messages.get(1).equals(new NodeCapabilities.Message("user", input))), any(), eq(Workload.INTERACTIVE), eq(OutputContract.OBJECT));
    }

    @Test
    void rejectsUnknownPortsReservedFieldsAndMalformedModelOutput() throws Exception {
        for (String bad : new String[]{CLASSIFY.replace("\"id\":\"order\"", "\"id\":\"chat\""),
                CLASSIFY.replace("\"port\":\"chat\"", "\"port\":\"bad\""),
                CLASSIFY.replace("\"name\":\"cost\"", "\"name\":\"usage\"")}) {
            assertThatThrownBy(() -> prepare(bad, Map.of("q", "x"))).isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(calls, models);
        for (String answer : new String[]{"{\"class_id\":\"other\"}", ORDER + ORDER, "null",
                "{\"class_id\":\"chat\",\"class_id\":\"order\"}"}) {
            model(answer);
            assertThat(run(CLASSIFY, Map.of("q", "x")).output("z")).isNull();
            verify(calls).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), eq(OutputContract.OBJECT));
            clearInvocations(calls);
        }
        for (String answer : new String[]{DATA.replace("false", "\"false\""), DATA.replace("12.5", "1e5000"),
                DATA.replace("12.5", "null"), DATA + "[]", DATA.replace("}", ",\"extra\":1}"), "{}"}) {
            model(ORDER, answer);
            assertThat(run(CLASSIFY, Map.of("q", "x")).output("z")).isNull();
            verify(calls, times(2)).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), eq(OutputContract.OBJECT));
            clearInvocations(calls);
        }
    }

    @Test
    void listOperatorsHaveStableOrderAndBoundedSlices() throws Exception {
        String graph = """
            {"nodes":[{"id":"s","data":{"type":"start","variables":[{"variable":"x","type":"paragraph"}]}},
              {"id":"t","data":{"type":"tool","tool":"text.split","arguments":{"text":{"ref":["s","x"]},"separator":","}}},
              {"id":"f","data":{"type":"list-operator","selector":["t","items"],"unique":true,"order":"asc","offset":1,"limit":2}},
              {"id":"z","data":{"type":"end","outputs":[{"variable":"picked","value_selector":["f","result"]},
                    {"variable":"count","value_selector":["f","length"]}]}}],
             "edges":[{"source":"s","target":"t"},{"source":"t","target":"f"},{"source":"f","target":"z"}]}
            """;
        var sorted = run(graph, Map.of("x","b,a,c,b,d")).output("z");
        assertThat(sorted.path("picked").toString()).isEqualTo("[\"b\",\"c\"]");
        assertThat(sorted.path("count").asInt()).isEqualTo(2);
        assertThat(run(graph, Map.of("x", "a")).output("z").path("picked").isEmpty()).isTrue();
        assertThatThrownBy(() -> prepare(graph.replace("\"limit\":2", "\"limit\":0"), Map.of("x", "1")))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(models, calls);
    }
}
