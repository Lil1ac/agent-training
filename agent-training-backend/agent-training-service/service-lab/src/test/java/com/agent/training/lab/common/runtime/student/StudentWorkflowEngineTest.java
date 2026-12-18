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
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudentWorkflowEngineTest {
    private final ObjectMapper json = new ObjectMapper();
    private final PlatformModelClient models = mock(PlatformModelClient.class);
    private final KnowledgeAccessClient knowledge = mock(KnowledgeAccessClient.class);
    private final WorkflowResourceAuthorization access = mock(WorkflowResourceAuthorization.class);
    private final NodeCapabilities nodes = mock(NodeCapabilities.class);
    private final StudentWorkflowEngine engine = new StudentWorkflowEngine(json, models, knowledge, access, nodes);
    private final UUID user = UUID.randomUUID();
    private final UUID corpus = UUID.randomUUID();
    private final PlatformModelBinding model = new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "test", 4L);

    @AfterEach
    void shutdown() { engine.close(); }

    @Test
    void executesParallelStudentBranchesAndBindsOnlyCheckedEvidenceAndRoles() throws Exception {
        when(models.resolveChat("p", "test")).thenReturn(model);
        when(knowledge.getWorkflowRevision(corpus, user)).thenReturn("r1");
        var gate = new CyclicBarrier(2);
        when(nodes.search(eq(user), eq(corpus), any(), eq("查资料"), eq(2), isNull(), eq("r1"), eq(Workload.INTERACTIVE))).thenAnswer(call -> {
            gate.await(3, TimeUnit.SECONDS);
            return List.of(new NodeCapabilities.Passage(corpus, UUID.randomUUID(), UUID.randomUUID(),
                    call.getArgument(2) == NodeCapabilities.Search.FULL_TEXT ? "关键词" : "向量"));
        });
        var messages = List.of(new NodeCapabilities.Message("system", "仅依据材料"),
                new NodeCapabilities.Message("user", "查资料/关键词/向量"));
        when(nodes.complete(user, model, messages, Map.of("max_tokens", 2048), Workload.INTERACTIVE, OutputContract.TEXT))
                .thenReturn(new NodeCapabilities.Completion("已解答", 21L, 3L));
        var prepared = engine.prepare(user, graph(), Map.of("question", "查资料"));
        var result = engine.execute(user, prepared, "run1", Duration.ofSeconds(5), NodeJournal.NONE);
        assertThat(result.output("end").path("answer").asText()).isEqualTo("已解答");
        assertThat(result.output("chat").at("/usage/prompt_tokens").asInt()).isEqualTo(21);
        assertThat(result.output("k").at("/result/0/metadata/dataset_id").asText()).isEqualTo(corpus.toString());
        verify(nodes).complete(user, model, messages, Map.of("max_tokens", 2048), Workload.INTERACTIVE, OutputContract.TEXT);
        verify(access, atLeastOnce()).authorizeDataset(user, corpus);
    }

    @Test
    void unreadyModelWrongDatasetAndResourceDriftCannotProduceAnAnswer() throws Exception {
        when(knowledge.getWorkflowRevision(corpus, user)).thenReturn("r1");
        assertThatThrownBy(() -> engine.prepare(user, graph(), Map.of("question", "q")))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(nodes);
        when(models.resolveChat("p", "test")).thenReturn(model);
        var prepared = engine.prepare(user, graph(), Map.of("question", "q"));
        when(nodes.search(any(), any(), any(), any(), anyInt(), isNull(), eq("r1"), eq(Workload.INTERACTIVE))).thenReturn(List.of(
                new NodeCapabilities.Passage(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "foreign")));
        var result = engine.execute(user, prepared, "r", Duration.ofSeconds(2), NodeJournal.NONE);
        assertThat(result.nodes().get("k").status()).isEqualTo(WorkflowDag.Status.FAILED);
        assertThat(result.output("chat")).isNull();
        verify(nodes, never()).complete(any(), any(), any(), any(), eq(Workload.INTERACTIVE), eq(OutputContract.TEXT));
        when(knowledge.getWorkflowRevision(corpus, user)).thenReturn("r2");
        assertThatThrownBy(() -> engine.verify(user, prepared)).hasMessageContaining("版本");
    }

    private Map<String, Object> graph() throws Exception {
        return json.readValue("""
            {"nodes":[
              {"id":"s","data":{"type":"start","variables":[{"type":"text-input","variable":"question"}]}},
              {"id":"k","data":{"type":"knowledge-retrieval","dataset_id":"%s","retrieval":{"top_k":2,"search_method":"full_text_search"},"query_variable_selector":["s","question"]}},
              {"id":"v","data":{"type":"knowledge-retrieval","dataset_id":"%s","retrieval":{"top_k":2},"query_variable_selector":["s","question"]}},
              {"id":"chat","data":{"type":"llm","model":{"provider":"p","name":"test","mode":"chat"},
                 "context":{"enabled":true,"variable_selector":["v","result"]},
                 "prompt_template":[{"role":"system","text":"仅依据材料"},{"role":"user","text":"{{#s.question#}}/{{#k.result#}}/{{#context#}}"}]}},
              {"id":"end","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["chat","text"]}]}}],
             "edges":[{"source":"s","target":"k"},{"source":"s","target":"v"},
                      {"source":"k","target":"chat"},{"source":"v","target":"chat"},{"source":"chat","target":"end"}]}
            """.formatted(corpus, corpus), Map.class);
    }
}
