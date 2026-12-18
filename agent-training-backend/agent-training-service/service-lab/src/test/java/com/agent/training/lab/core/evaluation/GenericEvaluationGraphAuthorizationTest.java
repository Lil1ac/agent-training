package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.resource.dto.KnowledgeAccessRequest;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class GenericEvaluationGraphAuthorizationTest {
    @Test
    void bothProjectionPathsCheckTheDatasetWithTheActualStudentIdentity() throws Exception {
        var mapper = new ObjectMapper();
        UUID dataset = UUID.randomUUID();
        UUID student = UUID.randomUUID();
        Map<String, Object> graph = mapper.readValue("""
                {"nodes":[
                  {"id":"start","data":{"type":"start","variables":[{"variable":"question","type":"paragraph","required":true}]}},
                  {"id":"retriever","data":{"type":"knowledge-retrieval","dataset_id":"%s",
                    "query_variable_selector":["start","question"],"retrieval":{"top_k":3}}},
                  {"id":"model","data":{"type":"llm","model":{"provider":"fixture","name":"judge","mode":"chat"},
                    "context":{"enabled":true,"variable_selector":["retriever","result"]},
                    "prompt_template":[{"role":"user","text":"{{#start.question#}}：{{#context#}}"}]}},
                  {"id":"end","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["model","text"]}]}}],
                  "edges":[{"source":"start","target":"retriever"},{"source":"retriever","target":"model"},
                           {"source":"model","target":"end"}]}
                """.formatted(dataset), new TypeReference<>() {});
        var generic = GenericEvaluationGraph.prepare(graph, dataset, Map.of("question", "谁审批"), mapper);
        var qa = com.agent.training.common.workflow.plan.GradingPlan.compile(mapper.valueToTree(graph), dataset);
        qa.knowledgeQuestion();
        var access = mock(KnowledgeAccessClient.class);
        var request = new KnowledgeAccessRequest(student, List.of(dataset.toString()));
        when(access.authorize(request)).thenThrow(new BusinessException(403, "无权访问指定的知识库"));
        var authorization = new WorkflowResourceAuthorization(access);

        assertThatThrownBy(() -> authorization.authorize(student, generic.graph())).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> authorization.authorize(student, graph)).isInstanceOf(BusinessException.class);
        verify(access, times(2)).authorize(request);
    }
}
