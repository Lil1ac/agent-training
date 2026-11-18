package com.agent.training.lab.core.evaluation;

import com.agent.training.dify.client.KnowledgeAccessClient;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.task.dto.KnowledgeQaGradingConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

@Component
@RequiredArgsConstructor
class KnowledgeQaEvaluationRunner {
    private final KnowledgeAccessClient knowledge;
    private final WorkflowResourceAuthorization authorization;
    private final KnowledgeQaEngine engine;
    private final KnowledgeQaJudge judge;
    private final ObjectMapper mapper;

    Case run(Map<String, Object> graph, KnowledgeQaGradingConfig settings, KnowledgeQaGradingConfig.Case test,
             UUID user, UUID task) {
        Map<String, String> inputs = Map.of("question", test.question());
        KnowledgeQaGraph.Prepared run;
        try {
            run = KnowledgeQaGraph.prepare(graph, settings.datasetId(), mapper);
        } catch (IllegalArgumentException invalid) {
            return result(test, Status.FAILED, inputs, null,
                    List.of(new Check("GRAPH", Status.FAILED, invalid.getMessage())), null, null, null, null);
        }
        // 检索前后核对资料版本，管理员同步变更不能变成学生的判题失败。
        if (!pinned(settings)) return unavailable(test, inputs, "绑定的课程资料版本不可用或已变化");
        String answer;
        KnowledgeQaRules.Result checks;
        try {
            authorization.authorize(user, run.graph());
            var result = engine.execute(run.graph(), inputs, user, task, run.retrievalId(), Duration.ofSeconds(65));
            if (!result.succeeded()) return unavailable(test, inputs, "问答运行未确认完成，请教师核查");
            if (!pinned(settings)) return unavailable(test, inputs, "运行期间课程资料版本发生变化");
            answer = result.output("answer");
            checks = KnowledgeQaRules.assess(test, answer, result.retrieval(), settings.datasetId());
        } catch (MeetingNotesEvaluationRunner.CapacityUnavailable busy) {
            throw busy;
        } catch (RuntimeException unavailable) {
            return unavailable(test, inputs, "课程资料或运行服务暂不可用");
        }
        if (checks.status() != Status.PASSED) {
            String reason = checks.status() == Status.REVIEW_REQUIRED ? "检索证据暂不可核验" : null;
            return result(test, checks.status(), inputs, answer, checks.checks(), reason, checks.evidence(), null, null);
        }
        // 模型建议和教师评分是两份独立证据。即使所有建议都通过，也必须等待教师确认。
        var judgments = judge.assess(settings, test, answer, checks.evidence());
        return result(test, Status.REVIEW_REQUIRED, inputs, answer, checks.checks(), "语义项待教师逐项确认",
                checks.evidence(), judgments, true);
    }

    private boolean pinned(KnowledgeQaGradingConfig settings) {
        try {
            return settings.datasetRevision() != null
                    && settings.datasetRevision().equals(knowledge.getGradingCorpusRevision(settings.datasetId()));
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static Case unavailable(KnowledgeQaGradingConfig.Case test, Map<String, String> inputs, String reason) {
        return result(test, Status.REVIEW_REQUIRED, inputs, null, List.of(), reason, null, null, null);
    }

    private static Case result(KnowledgeQaGradingConfig.Case test, Status status, Map<String, String> inputs,
                               String answer, List<Check> checks, String reason, List<Evidence> evidence,
                               List<Judgment> judgments, Boolean requiresReview) {
        String bounded = answer == null || answer.length() <= 8000 ? answer : answer.substring(0, 8000);
        return new Case(test.name(), status, inputs, bounded, checks, reason, evidence, judgments, requiresReview,
                test.referenceText(), test.expectedFacts(), test.citation());
    }
}
