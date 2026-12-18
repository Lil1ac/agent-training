package com.agent.training.lab.common.runtime.student;

import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.dag.NodeJournal;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.model.client.PlatformModelClient;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class NativeTransformTest {
    private final ObjectMapper json = new ObjectMapper();
    private final KnowledgeAccessClient knowledge = mock(KnowledgeAccessClient.class);
    private final WorkflowResourceAuthorization access = mock(WorkflowResourceAuthorization.class);
    private final NodeCapabilities calls = mock(NodeCapabilities.class);
    private final StudentWorkflowEngine engine = new StudentWorkflowEngine(json, mock(PlatformModelClient.class),
            knowledge, access, calls);
    private final UUID actor = UUID.randomUUID();
    private final UUID dataset = UUID.randomUUID();
    private final UUID document = UUID.randomUUID();

    private static final String GRAPH = """
        {"nodes":[{"id":"s","data":{"type":"start","variables":[
             {"variable":"n","type":"number"},{"variable":"q","type":"paragraph"}]}},
          {"id":"c","data":{"type":"code","language":"training.expr/1","code":"-(x+1) * 2 + 15 % 4 / 2",
            "variables":[{"variable":"x","value_selector":["s","n"]}]}},
          {"id":"z","data":{"type":"answer","answer":"{{#s.q#}} = {{#c.result#}}"}}],
         "edges":[{"source":"s","target":"c"},{"source":"c","target":"z"}]}
        """;
    private final String docGraph = """
        {"nodes":[{"id":"s","data":{"type":"start","variables":[]}},
          {"id":"d","data":{"type":"document-extractor","dataset_id":"%s","document_id":"%s"}},
          {"id":"z","data":{"type":"answer","answer":"{{#d.text#}}"}}],
         "edges":[{"source":"s","target":"d"},{"source":"d","target":"z"}]}
        """.formatted(dataset, document);

    @AfterEach
    void shutdown() { engine.close(); }

    private StudentWorkflowEngine.Prepared prepare(String graph) throws Exception {
        return engine.prepare(actor, json.readValue(graph, new TypeReference<>() {}),
                graph.contains("training.expr/") ? Map.of("n", 3, "q", "{{#c.result#}}") : Map.of());
    }

    private WorkflowDag.Result run(String graph) throws Exception {
        return engine.execute(actor, prepare(graph), "run", Duration.ofSeconds(5), NodeJournal.NONE);
    }

    @Test
    void evaluatesNumbersWithPrecedenceAndRendersAnswerOnlyOnce() throws Exception {
        var result = run(GRAPH);
        assertThat(result.output("c").path("result").decimalValue()).isEqualByComparingTo("-6.5");
        assertThat(result.output("z").toString()).isEqualTo("{\"answer\":\"{{#c.result#}} = -6.5\"}");
        assertThat(run(GRAPH.replace("15 % 4 / 2", "2.5 / 0")).output("z")).isNull();
        verifyNoInteractions(knowledge, access, calls);
    }

    @Test
    void rejectsScriptsWrongTypesUnusedVariablesUnknownSymbolsAndConflictingTerminals() {
        for (String bad : new String[]{"python", "1 +", "x + missing", "n.toString()", "x; 2", "x ** 2",
                "1 + 2", "x + 123456789012345678901234567890123456789", "-".repeat(50) + "x",
                "(".repeat(40) + "x" + ")".repeat(40), "x+".repeat(140) + "x"}) {
            assertThatThrownBy(() -> prepare(GRAPH.replace("-(x+1) * 2 + 15 % 4 / 2", bad)))
                    .as(bad).isInstanceOf(IllegalArgumentException.class);
        }
        for (String bad : new String[]{GRAPH.replace("training.expr/1", "python3"),
                GRAPH.replace("[\"s\",\"n\"]", "[\"s\",\"q\"]"),
                GRAPH.replace("\"nodes\":[", "\"nodes\":[{\"id\":\"other\",\"data\":{\"type\":\"end\"}},"),
                GRAPH.replace("{{#s.q#}}", "{{#absent.q#}}")}) {
            assertThatThrownBy(() -> prepare(bad)).isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(knowledge, access, calls);
    }

    @Test
    void singleDocumentRequiresCurrentDocumentRevision() throws Exception {
        assertThatThrownBy(() -> prepare(docGraph)).hasMessageContaining("文档");
        var first = "a".repeat(64);
        when(knowledge.getWorkflowDocumentRevision(dataset, document, actor))
                .thenReturn(com.agent.training.common.model.ApiResponse.success(first));
        var prepared = prepare(docGraph);
        verify(access, org.mockito.Mockito.times(2)).authorizeDataset(actor, dataset);
        assertThat(prepared.bindings().corpora()).isEmpty();
        assertThat(prepared.bindings().endpoints()).containsEntry("d", first);
        verify(knowledge, never()).getWorkflowRevision(any(), any());
        when(knowledge.getWorkflowDocumentRevision(dataset, document, actor))
                .thenReturn(com.agent.training.common.model.ApiResponse.success("b".repeat(64)));
        var result = engine.execute(actor, prepared, "run", Duration.ofSeconds(5), NodeJournal.NONE);
        assertThat(result.output("z")).isNull();
        verifyNoInteractions(calls);
        assertThatThrownBy(() -> prepare(docGraph.replace(document.toString(), "file:///tmp/input")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
