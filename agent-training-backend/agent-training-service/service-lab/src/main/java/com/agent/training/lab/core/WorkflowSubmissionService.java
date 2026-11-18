package com.agent.training.lab.core;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.lab.common.runtime.GraphSnapshotRunClient;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class WorkflowSubmissionService {

    private final WorkflowRunStore store;
    private final ExecutionClient executionClient;
    private final ObjectMapper mapper;

    public List<WorkflowRunStore.Submission> list(UUID taskId, UUID userId) {
        return store.listSubmissions(taskId, userId);
    }

    public Detail get(UUID submittedRunId) {
        var evidence = store.findSubmission(submittedRunId);
        if (evidence == null) throw new BusinessException("submission_not_found", "未找到该交卷记录");

        var submission = evidence.submission();
        JsonNode graph = readJson(evidence.graphData());
        JsonNode terminal = readJson(evidence.terminalEvent());
        ExecutionTraceDTO trace = resolveTrace(evidence);
        JsonNode terminalOutputs = terminal == null || (trace != null && trace.getOutputs() != null)
                ? null : terminal.at("/data/outputs");
        return new Detail(submittedRunId, submission.userId(), submission.taskId(), submission.mode(),
                submission.submittedAt(), evidence.taskVersionId(), evidence.finishedAt(), WorkflowRun.Status.SUCCEEDED,
                graphForReview(graph), terminalOutputs, trace, evidence.auditDelivered(),
                appMode(graph, terminal, trace), store.previousSubmissionId(submission));
    }

    private ExecutionTraceDTO resolveTrace(WorkflowRunStore.SubmissionEvidence evidence) {
        var submission = evidence.submission();
        try {
            // 确认投递与清除待投递载荷发生在同一次更新；两个来源都只按交卷运行 ID 读取。
            ExecutionTraceDTO trace = evidence.auditPayload() != null
                    ? mapper.readValue(evidence.auditPayload(), ExecutionTraceDTO.class)
                    : evidence.auditDelivered() ? executionClient.getTrace(submission.submittedRunId()) : null;
            String mode = "standard".equals(submission.mode()) ? "STANDARD" : "EXPERIMENT";
            if (trace != null && submission.submittedRunId().equals(trace.getId())
                    && submission.userId().equals(trace.getUserId()) && submission.taskId().equals(trace.getTaskId())
                    && evidence.progressId().equals(trace.getWorkflowId()) && mode.equalsIgnoreCase(trace.getExecutionMode())
                    && Objects.equals(evidence.taskVersionId(), trace.getTaskVersionId())) {
                return trace;
            }
            if (trace != null) log.warn("交卷轨迹身份不匹配 submittedRunId={}", submission.submittedRunId());
        } catch (FeignException | BusinessException | JsonProcessingException e) {
            log.warn("交卷轨迹暂不可读 submittedRunId={}, cause={}", submission.submittedRunId(), e.getClass().getSimpleName());
        }
        return null;
    }

    private JsonNode readJson(String json) {
        if (json == null) return null;
        try {
            return mapper.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法解析已保存的交卷快照", e);
        }
    }

    private static JsonNode graphForReview(JsonNode graph) {
        // 保留变量名和类型便于读图，教师端无需看到学生用于实际运行的密值。
        stripSecretValues(graph.path("environment_variables"));
        stripSecretValues(graph.at("/workflow/environment_variables"));
        return graph;
    }

    private static void stripSecretValues(JsonNode variables) {
        for (JsonNode variable : variables) {
            if (variable instanceof ObjectNode object && ("secret".equalsIgnoreCase(variable.path("value_type").asText())
                    || "secret".equalsIgnoreCase(variable.path("type").asText()))) {
                object.remove("value");
            }
        }
    }

    private static String appMode(JsonNode graph, JsonNode terminal, ExecutionTraceDTO trace) {
        String storedMode = graph.path("app_mode").asText(null);
        if (storedMode != null) return storedMode;
        if ((trace != null && trace.getConversationId() != null && !trace.getConversationId().isBlank())
                || (terminal != null && !terminal.path("conversation_id").asText("").isBlank())) {
            return GraphSnapshotRunClient.APP_MODE_ADVANCED_CHAT;
        }
        return null;
    }

    public record Detail(UUID submittedRunId, UUID userId, UUID taskId, String mode, OffsetDateTime submittedAt,
                         UUID taskVersionId, OffsetDateTime finishedAt, WorkflowRun.Status status, JsonNode graphData,
                         JsonNode terminalOutputs, ExecutionTraceDTO trace, boolean auditDelivered, String difyAppMode,
                         UUID previousSubmittedRunId) {}
}
