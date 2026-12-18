package com.agent.training.lab.core.evaluation;

import com.agent.training.task.dto.MeetingNotesGradingConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

@Component
@RequiredArgsConstructor
public class MeetingNotesEvaluationRunner {
    private static final Duration CASE_TIMEOUT = Duration.ofSeconds(30);
    private static final String UNCONFIRMED = "判题运行终态未能确认";

    private final com.agent.training.lab.common.runtime.student.StudentWorkflowEngine student;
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
            // 专项题只允许三节点纯模板图。隐藏问题不写入学生事件或审计表。
            var prepared = student.prepare(user, work, inputs);
            var result = student.execute(user, prepared, UUID.randomUUID().toString(), CASE_TIMEOUT,
                    com.agent.training.lab.common.runtime.dag.NodeJournal.NONE);
            var outputs = result.output(prepared.plan().endId());
            if (outputs == null) return review(testCase, inputs, UNCONFIRMED);
            return MeetingNotesRules.assess(testCase.name(), inputs, outputs.path("minutes").textValue());
        } catch (RuntimeException failure) {
            return review(testCase, inputs, UNCONFIRMED);
        }
    }

    private static Case review(MeetingNotesGradingConfig.Case test, Map<String, String> inputs, String reason) {
        return new Case(test.name(), Status.ERROR, inputs, null, List.of(), reason);
    }

    static final class CapacityUnavailable extends RuntimeException {}
}
