package com.agent.training.lab.core.evaluation;

import com.agent.training.lab.common.runtime.GraphSnapshotRunClient;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class KnowledgeQaEngine {
    private static final Set<String> CAPACITY_CODES = Set.of("runtime_busy", "workflow_running");
    private final GraphSnapshotRunClient engine;
    private final ObjectMapper mapper;

    record Result(JsonNode terminal, JsonNode retrieval) {
        boolean succeeded() {
            return terminal != null && "succeeded".equalsIgnoreCase(terminal.path("status").asText());
        }

        String output(String field) {
            return terminal == null ? null : terminal.path("outputs").path(field).textValue();
        }
    }

    record EvidenceResult(JsonNode terminal, Map<String, JsonNode> retrievals) {
        boolean succeeded() {
            return terminal != null && "succeeded".equalsIgnoreCase(terminal.path("status").asText());
        }
    }

    Result execute(Map<String, Object> graph, Map<String, String> inputs, UUID user, UUID task,
                   String retrievalNode, Duration timeout) {
        var result = executeWithEvidence(graph, inputs, user, task,
                retrievalNode == null ? Set.of() : Set.of(retrievalNode), timeout);
        return new Result(result.terminal(), retrievalNode == null ? null : result.retrievals().get(retrievalNode));
    }

    EvidenceResult executeWithEvidence(Map<String, Object> graph, Map<String, String> inputs, UUID user, UUID task,
                                       Set<String> retrievalNodes, Duration timeout) {
        var request = DifyWorkflowRunRequest.builder().inputs(inputs).build();
        // 搜索节点先完成，终态确认后才使用已收集的证据。中途断开不等于学生答错。
        var evidence = new LinkedHashMap<String, JsonNode>();
        JsonNode terminal = engine.stream(graph, GraphSnapshotRunClient.APP_MODE_WORKFLOW, request, user, task, UUID.randomUUID())
                .filter(event -> event.data() != null && !event.data().isBlank() && !"ping".equals(event.event()))
                .map(event -> parse(event.data()))
                .doOnNext(event -> {
                    JsonNode node = event.path("data");
                    String nodeId = node.path("node_id").asText();
                    if ("node_finished".equals(event.path("event").asText()) && retrievalNodes.contains(nodeId)
                            && "knowledge-retrieval".equals(node.path("node_type").asText())
                            && "succeeded".equalsIgnoreCase(node.path("status").asText())) {
                        evidence.put(nodeId, node.path("outputs"));
                    }
                })
                .filter(event -> Set.of("workflow_finished", "error").contains(event.path("event").asText()))
                .next().timeout(timeout).block();
        if (terminal != null && CAPACITY_CODES.contains(terminal.path("code").asText())) {
            throw new MeetingNotesEvaluationRunner.CapacityUnavailable();
        }
        return new EvidenceResult(terminal == null ? null : terminal.path("data"), Map.copyOf(evidence));
    }

    private JsonNode parse(String data) {
        try {
            JsonNode event = mapper.readTree(data);
            return event == null ? mapper.createObjectNode() : event;
        } catch (JsonProcessingException invalid) {
            return mapper.createObjectNode();
        }
    }
}
