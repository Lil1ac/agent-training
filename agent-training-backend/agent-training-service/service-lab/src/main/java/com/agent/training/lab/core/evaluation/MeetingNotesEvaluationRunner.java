package com.agent.training.lab.core.evaluation;

import com.agent.training.lab.common.runtime.GraphSnapshotRunClient;
import com.agent.training.task.dto.MeetingNotesGradingConfig;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

@Component
@RequiredArgsConstructor
public class MeetingNotesEvaluationRunner {
    private static final Duration CASE_TIMEOUT = Duration.ofSeconds(30);
    private static final Set<String> CAPACITY_CODES = Set.of("runtime_busy", "workflow_running");
    private static final String UNCONFIRMED = "判题运行终态未能确认";

    private final GraphSnapshotRunClient engine;
    private final ObjectMapper mapper;
    private final Semaphore previewSlot = new Semaphore(1);

    Case preview(Map<String, Object> graph, MeetingNotesGradingConfig.Case testCase, UUID user, UUID task) {
        if (!previewSlot.tryAcquire()) throw new CapacityUnavailable();
        try {
            return run(graph, testCase, user, task);
        } finally {
            previewSlot.release();
        }
    }

    Case run(Map<String, Object> graph, MeetingNotesGradingConfig.Case testCase, UUID user, UUID task) {
        var inputs = Map.of("topic", testCase.topic(), "decisions", testCase.decisions(), "actions", testCase.actions());
        Map<String, Object> work;
        try {
            work = MeetingNotesGraph.forEvaluation(graph);
        } catch (IllegalArgumentException invalid) {
            return new Case(testCase.name(), Status.FAILED, inputs, null,
                    List.of(new Check("GRAPH", Status.FAILED, invalid.getMessage())), null);
        }

        try {
            var request = DifyWorkflowRunRequest.builder().inputs(inputs).build();
            JsonNode terminal = engine.stream(work, GraphSnapshotRunClient.APP_MODE_WORKFLOW, request, user, task,
                            UUID.randomUUID())
                    .filter(event -> event.data() != null && !event.data().isBlank())
                    .map(event -> parseEvent(event.data()))
                    .filter(event -> Set.of("workflow_finished", "error").contains(event.path("event").asText()))
                    .next()
                    .timeout(CASE_TIMEOUT)
                    .block();

            if (terminal == null) return review(testCase, inputs, UNCONFIRMED);
            if (CAPACITY_CODES.contains(terminal.path("code").asText())) throw new CapacityUnavailable();
            if ("succeeded".equals(terminal.path("data").path("status").asText())) {
                JsonNode minutes = terminal.path("data").path("outputs").path("minutes");
                return MeetingNotesRules.assess(testCase.name(), inputs, minutes.isTextual() ? minutes.textValue() : null);
            }
            // 模板沙箱故障和引擎中断无法可靠归因给学生。保留用例并标记评测异常。
            return review(testCase, inputs, "正式用例未能完成");
        } catch (CapacityUnavailable capacity) {
            throw capacity;
        } catch (RuntimeException failure) {
            return review(testCase, inputs, UNCONFIRMED);
        }
    }

    private JsonNode parseEvent(String event) {
        try {
            JsonNode body = mapper.readTree(event);
            if (body != null && body.isObject()) return body;
        } catch (JsonProcessingException invalid) {
            return mapper.createObjectNode();
        }
        return mapper.createObjectNode();
    }

    private static Case review(MeetingNotesGradingConfig.Case test, Map<String, String> inputs, String reason) {
        return new Case(test.name(), Status.ERROR, inputs, null, List.of(), reason);
    }

    static final class CapacityUnavailable extends RuntimeException {}
}
