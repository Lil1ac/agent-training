package com.agent.training.standard.validator;

import com.agent.training.standard.dto.StandardStepProtocolDTO;
import com.agent.training.standard.dto.StepValidationResultDTO;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class StandardStepValidatorEngineTest {

    @Test
    void shouldPassNodeExistsById() {
        Map<String, Object> graph = graphWithNodes(
                node("start-1", "start", Map.of()),
                node("llm-1", "llm", Map.of())
        );
        StandardStepProtocolDTO.ValidatorDTO v = new StandardStepProtocolDTO.ValidatorDTO();
        v.setType("NODE_EXISTS");
        v.setNodeId("llm-1");
        v.setNodeType("llm");
        StandardStepProtocolDTO.StepDTO step = new StandardStepProtocolDTO.StepDTO();
        step.setValidators(List.of(v));
        StepValidationResultDTO result = new StandardStepValidatorEngine().validate(step, graph);
        assertTrue(result.isPassed());
    }

    @Test
    void shouldFailNodeExistsWhenNodeMissing() {
        Map<String, Object> graph = graphWithNodes(node("start-1", "start", Map.of()));
        StandardStepProtocolDTO.ValidatorDTO v = new StandardStepProtocolDTO.ValidatorDTO();
        v.setType("NODE_EXISTS");
        v.setNodeId("llm-1");
        StandardStepProtocolDTO.StepDTO step = new StandardStepProtocolDTO.StepDTO();
        step.setValidators(List.of(v));
        StepValidationResultDTO result = new StandardStepValidatorEngine().validate(step, graph);
        assertFalse(result.isPassed());
        assertEquals("NODE_EXISTS", result.getErrors().get(0).getCode());
    }

    @Test
    void shouldPassEdgeExistsById() {
        Map<String, Object> graph = graphWithNodesAndEdges(
                List.of(node("start-1", "start", Map.of()), node("llm-1", "llm", Map.of())),
                List.of(edge("start-1", "llm-1"))
        );
        StandardStepProtocolDTO.ValidatorDTO v = new StandardStepProtocolDTO.ValidatorDTO();
        v.setType("EDGE_EXISTS");
        v.setSourceNodeId("start-1");
        v.setTargetNodeId("llm-1");
        StandardStepProtocolDTO.StepDTO step = new StandardStepProtocolDTO.StepDTO();
        step.setValidators(List.of(v));
        StepValidationResultDTO result = new StandardStepValidatorEngine().validate(step, graph);
        assertTrue(result.isPassed());
    }

    @Test
    void shouldPassFieldEqualsById() {
        Map<String, Object> graph = graphWithNodes(
                node("llm-1", "llm", Map.of("model", Map.of("name", "gpt-4")))
        );
        StandardStepProtocolDTO.ValidatorDTO v = new StandardStepProtocolDTO.ValidatorDTO();
        v.setType("FIELD_EQUALS");
        v.setNodeId("llm-1");
        v.setFieldPath("model.name");
        v.setEqualsTo("gpt-4");
        StandardStepProtocolDTO.StepDTO step = new StandardStepProtocolDTO.StepDTO();
        step.setValidators(List.of(v));
        StepValidationResultDTO result = new StandardStepValidatorEngine().validate(step, graph);
        assertTrue(result.isPassed());
    }

    @Test
    void shouldFailFieldEquals() {
        Map<String, Object> graph = graphWithNodes(
                node("n1", "start", Map.of("variables", List.of()))
        );
        StandardStepProtocolDTO.ValidatorDTO v = new StandardStepProtocolDTO.ValidatorDTO();
        v.setType("FIELD_EQUALS");
        v.setNodeId("n1");
        v.setFieldPath("variables");
        v.setEqualsTo(List.of(Map.of("variable", "query")));
        v.setMessage("必须配置 variables");
        StandardStepProtocolDTO.StepDTO step = new StandardStepProtocolDTO.StepDTO();
        step.setValidators(List.of(v));
        StepValidationResultDTO result = new StandardStepValidatorEngine().validate(step, graph);
        assertFalse(result.isPassed());
        assertEquals("FIELD_EQUALS", result.getErrors().get(0).getCode());
    }

    @Test
    void shouldPassFieldEqualsPromptTemplateSystemAndUser() {
        List<Map<String, Object>> promptTemplate = List.of(
                Map.<String, Object>of("role", "system", "text", "You are a helpful assistant."),
                Map.<String, Object>of("role", "user", "text", "Hello")
        );
        Map<String, Object> graph = graphWithNodes(
                node("llm-1", "llm", Map.of("prompt_template", promptTemplate))
        );
        StandardStepProtocolDTO.ValidatorDTO vSystem = new StandardStepProtocolDTO.ValidatorDTO();
        vSystem.setType("FIELD_EQUALS");
        vSystem.setNodeId("llm-1");
        vSystem.setFieldPath("data.prompt_template.system");
        StandardStepProtocolDTO.ValidatorDTO vUser = new StandardStepProtocolDTO.ValidatorDTO();
        vUser.setType("FIELD_EQUALS");
        vUser.setNodeId("llm-1");
        vUser.setFieldPath("data.prompt_template.user");
        StandardStepProtocolDTO.StepDTO step1 = new StandardStepProtocolDTO.StepDTO();
        step1.setValidators(List.of(vSystem));
        StandardStepProtocolDTO.StepDTO step2 = new StandardStepProtocolDTO.StepDTO();
        step2.setValidators(List.of(vUser));
        assertTrue(new StandardStepValidatorEngine().validate(step1, graph).isPassed());
        assertTrue(new StandardStepValidatorEngine().validate(step2, graph).isPassed());
    }

    @Test
    void shouldPassNodeExistsAndFieldEqualsForAgentNode() {
        Map<String, Object> agentData = new HashMap<>();
        agentData.put("type", "agent");
        agentData.put("title", "Agent");
        agentData.put("agent_strategy_provider_name", "langgenius/agent/agent");
        agentData.put("agent_strategy_name", "function_calling");
        agentData.put("agent_strategy_label", "FunctionCalling");
        agentData.put("agent_parameters", Map.of(
                "model", Map.of("type", "constant", "value", Map.of("provider", "langgenius/tongyi/tongyi", "model", "qwen3-8b"))
        ));
        Map<String, Object> agentNode = new HashMap<>();
        agentNode.put("id", "1771595862564");
        agentNode.put("type", "custom");
        agentNode.put("data", agentData);

        Map<String, Object> graph = graphWithNodesAndEdges(List.of(agentNode), List.of());

        StandardStepProtocolDTO.ValidatorDTO vExists = new StandardStepProtocolDTO.ValidatorDTO();
        vExists.setType("NODE_EXISTS");
        vExists.setNodeId("1771595862564");
        vExists.setNodeType("agent");
        StandardStepProtocolDTO.StepDTO step1 = new StandardStepProtocolDTO.StepDTO();
        step1.setValidators(List.of(vExists));
        assertTrue(new StandardStepValidatorEngine().validate(step1, graph).isPassed(), "NODE_EXISTS(agent) should pass");

        StandardStepProtocolDTO.ValidatorDTO vStrategy = new StandardStepProtocolDTO.ValidatorDTO();
        vStrategy.setType("FIELD_EQUALS");
        vStrategy.setNodeId("1771595862564");
        vStrategy.setFieldPath("agent_strategy_name");
        vStrategy.setEqualsTo("function_calling");
        StandardStepProtocolDTO.StepDTO step2 = new StandardStepProtocolDTO.StepDTO();
        step2.setValidators(List.of(vStrategy));
        assertTrue(new StandardStepValidatorEngine().validate(step2, graph).isPassed(), "FIELD_EQUALS(agent_strategy_name) should pass");

        StandardStepProtocolDTO.ValidatorDTO vProvider = new StandardStepProtocolDTO.ValidatorDTO();
        vProvider.setType("FIELD_EQUALS");
        vProvider.setNodeId("1771595862564");
        vProvider.setFieldPath("agent_strategy_provider_name");
        vProvider.setEqualsTo("langgenius/agent/agent");
        StandardStepProtocolDTO.StepDTO step3 = new StandardStepProtocolDTO.StepDTO();
        step3.setValidators(List.of(vProvider));
        assertTrue(new StandardStepValidatorEngine().validate(step3, graph).isPassed(), "FIELD_EQUALS(agent_strategy_provider_name) should pass");
    }

    @Test
    void shouldFailFieldEqualsPromptTemplateUserWhenEmpty() {
        List<Map<String, Object>> promptTemplate = List.of(
                Map.<String, Object>of("role", "system", "text", "You are helpful."),
                Map.<String, Object>of("role", "user", "text", " ")
        );
        Map<String, Object> graph = graphWithNodes(
                node("llm-1", "llm", Map.of("prompt_template", promptTemplate))
        );
        StandardStepProtocolDTO.ValidatorDTO v = new StandardStepProtocolDTO.ValidatorDTO();
        v.setType("FIELD_EQUALS");
        v.setNodeId("llm-1");
        v.setFieldPath("data.prompt_template.user");
        StandardStepProtocolDTO.StepDTO step = new StandardStepProtocolDTO.StepDTO();
        step.setValidators(List.of(v));
        StepValidationResultDTO result = new StandardStepValidatorEngine().validate(step, graph);
        assertFalse(result.isPassed());
        assertEquals("FIELD_EQUALS", result.getErrors().get(0).getCode());
    }

    @Test
    void shouldPassFieldEqualsAgentParametersToolsSameSetDifferentOrder() {
        Map<String, Object> studentTools = Map.of(
                "type", "constant",
                "value", List.of(
                        Map.of("provider_name", "time", "tool_name", "current_time", "extra", "ignored")
                )
        );
        Map<String, Object> expectedTools = Map.of(
                "type", "constant",
                "value", List.of(
                        Map.of("tool_name", "current_time", "provider_name", "time")
                )
        );
        Map<String, Object> agentParams = new HashMap<>();
        agentParams.put("tools", studentTools);
        Map<String, Object> graph = graphWithNodes(
                node("agent-1", "agent", Map.of("agent_parameters", agentParams))
        );
        StandardStepProtocolDTO.ValidatorDTO v = new StandardStepProtocolDTO.ValidatorDTO();
        v.setType("FIELD_EQUALS");
        v.setNodeId("agent-1");
        v.setFieldPath("data.agent_parameters.tools");
        v.setEqualsTo(expectedTools);
        StandardStepProtocolDTO.StepDTO step = new StandardStepProtocolDTO.StepDTO();
        step.setValidators(List.of(v));
        StepValidationResultDTO result = new StandardStepValidatorEngine().validate(step, graph);
        assertTrue(result.isPassed(), "工具列表应按 provider_name/tool_name 集合比较，与顺序和多余键无关");
    }

    @Test
    void shouldFailFieldEqualsAgentParametersToolsWhenDifferentSet() {
        Map<String, Object> studentTools = Map.of(
                "type", "constant",
                "value", List.of(Map.of("provider_name", "time", "tool_name", "current_time"))
        );
        Map<String, Object> expectedTools = Map.of(
                "type", "constant",
                "value", List.of(
                        Map.of("provider_name", "time", "tool_name", "current_time"),
                        Map.of("provider_name", "other", "tool_name", "other_tool")
                )
        );
        Map<String, Object> agentParams = new HashMap<>();
        agentParams.put("tools", studentTools);
        Map<String, Object> graph = graphWithNodes(
                node("agent-1", "agent", Map.of("agent_parameters", agentParams))
        );
        StandardStepProtocolDTO.ValidatorDTO v = new StandardStepProtocolDTO.ValidatorDTO();
        v.setType("FIELD_EQUALS");
        v.setNodeId("agent-1");
        v.setFieldPath("agent_parameters.tools");
        v.setEqualsTo(expectedTools);
        StandardStepProtocolDTO.StepDTO step = new StandardStepProtocolDTO.StepDTO();
        step.setValidators(List.of(v));
        StepValidationResultDTO result = new StandardStepValidatorEngine().validate(step, graph);
        assertFalse(result.isPassed());
        assertEquals("FIELD_EQUALS", result.getErrors().get(0).getCode());
    }

    private static Map<String, Object> graphWithNodes(Map<String, Object>... nodes) {
        List<Map<String, Object>> nodeList = new ArrayList<>();
        nodeList.addAll(List.of(nodes));
        return graphWithNodesAndEdges(nodeList, List.of());
    }

    private static Map<String, Object> graphWithNodesAndEdges(List<Map<String, Object>> nodes, List<Map<String, Object>> edges) {
        Map<String, Object> graph = new HashMap<>();
        graph.put("nodes", nodes);
        graph.put("edges", edges);
        return graph;
    }

    private static Map<String, Object> node(String id, String type, Map<String, Object> extraData) {
        Map<String, Object> data = new HashMap<>();
        data.put("type", type);
        data.putAll(extraData);

        Map<String, Object> node = new HashMap<>();
        node.put("id", id);
        node.put("data", data);
        return node;
    }

    private static Map<String, Object> edge(String source, String target) {
        Map<String, Object> edge = new HashMap<>();
        edge.put("id", "e-" + source + "-" + target);
        edge.put("source", source);
        edge.put("target", target);
        return edge;
    }
}

