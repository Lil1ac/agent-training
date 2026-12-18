package com.agent.training.lab.core.evaluation;

import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.lab.common.runtime.dag.NodeJournal;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class KnowledgeQaEngine {
    private final ObjectMapper mapper;
    private final StudentWorkflowEngine student;
    private final NodeCapabilities direct;

    String judge(UUID actor, UUID id, String provider, String name, Long revision, String instruction, String data) {
        // 原卷可能超过学生图的单字段上限。固定裁判只接收两条消息，不能执行工具或学生代码。
        var model = new PlatformModelBinding(id, "llm", provider, name, revision);
        try {
            return direct.complete(actor, model, java.util.List.of(
                    new NodeCapabilities.Message("system", instruction), new NodeCapabilities.Message("user", data)),
                    Map.of("temperature", 0.1, "max_tokens", 1200)).text();
        } catch (com.agent.training.lab.common.runtime.dag.WorkflowDag.NodeFailure failure) {
            if (failure.status() == com.agent.training.lab.common.runtime.dag.WorkflowDag.Status.BUSY) {
                throw new MeetingNotesEvaluationRunner.CapacityUnavailable();
            }
            throw failure;
        }
    }

    record CaseAttempt(UUID submissionId, int index, UUID token, StudentWorkflowEngine.Bindings bindings) {
        static CaseAttempt preview() { return new CaseAttempt(null, 0, UUID.randomUUID(), null); }

        UUID runId(UUID user, UUID task) {
            // 使用派生 ID 区分每次回放，数据库写回令牌不外传。
            return UUID.nameUUIDFromBytes((token + "/" + user + "/" + task).getBytes(StandardCharsets.UTF_8));
        }
    }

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
                   String retrievalNode, Duration timeout, CaseAttempt attempt) {
        var result = executeWithEvidence(graph, inputs, user, task,
                retrievalNode == null ? Set.of() : Set.of(retrievalNode), timeout, attempt);
        return new Result(result.terminal(), retrievalNode == null ? null : result.retrievals().get(retrievalNode));
    }

    EvidenceResult executeWithEvidence(Map<String, Object> graph, Map<String, String> inputs, UUID user, UUID task,
                                       Set<String> retrievalNodes, Duration timeout, CaseAttempt attempt) {
        // 隐藏问题、检索证据和模型输出绝不进入学员可订阅的运行事件。
        var prepared = student.prepare(user, graph, inputs);
        if (attempt.submissionId() != null && !prepared.bindings().equals(attempt.bindings())) {
            throw new IllegalStateException("交卷后资源版本已变化");
        }
        var result = student.execute(user, prepared, attempt.runId(user, task).toString(), timeout, NodeJournal.NONE);
        var outputs = result.output(prepared.plan().endId());
        if (outputs == null) return new EvidenceResult(null, Map.of());
        student.verify(user, prepared);
        var evidence = new LinkedHashMap<String, JsonNode>();
        for (String id : retrievalNodes) {
            var output = result.output(id);
            if (output != null) evidence.put(id, output);
        }
        return new EvidenceResult(mapper.createObjectNode().put("status", "succeeded").set("outputs", outputs),
                Map.copyOf(evidence));
    }
}
