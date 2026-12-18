package com.agent.training.lab.core.evaluation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class NativeEvaluationBoundaryTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void textTerminalExposesOneOutputAndDocumentCannotBypassRetrieval() throws Exception {
        String graph = """
            {"nodes":[{"id":"s","data":{"type":"start","variables":[{"variable":"q","type":"paragraph"}]}},
                {"id":"z","data":{"type":"answer","answer":"{{#s.q#}}"}}],
              "edges":[{"source":"s","target":"z"}]}
            """;
        var result = GenericEvaluationGraph.prepare(mapper.readValue(graph, new TypeReference<>() {}),
                null, Map.of("q", "x"), mapper);
        assertThat(result.availableOutputs()).containsExactly("answer");
        var dataset = UUID.randomUUID();
        String blocked = """
            {"nodes":[{"id":"s","data":{"type":"start","variables":[]}},
                {"id":"d","data":{"type":"document-extractor","dataset_id":"%s","document_id":"%s"}},
                {"id":"z","data":{"type":"answer","answer":"{{#d.text#}}"}}],
              "edges":[{"source":"s","target":"d"},{"source":"d","target":"z"}]}
            """.formatted(dataset, UUID.randomUUID());
        assertThatThrownBy(() -> GenericEvaluationGraph.prepare(mapper.readValue(blocked, new TypeReference<>() {}),
                dataset, Map.of(), mapper)).isInstanceOf(IllegalArgumentException.class);
    }
}
