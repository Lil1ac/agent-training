package com.agent.training.lab.core.evaluation;

import com.agent.training.resource.client.KnowledgeAccessClient;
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

    GradingWork prepare(Map<String, Object> graph, KnowledgeQaGradingConfig settings, KnowledgeQaGradingConfig.Case test,
                        UUID user, UUID task, KnowledgeQaEngine.CaseAttempt attempt) {
        Map<String, String> inputs = Map.of("question", test.question());
        String retrievalId;
        try {
            var plan = com.agent.training.common.workflow.plan.GradingPlan.compile(mapper.valueToTree(graph), settings.datasetId());
            retrievalId = plan.knowledgeQuestion();
            plan.plan().bind(mapper.valueToTree(inputs));
        } catch (IllegalArgumentException invalid) {
            return result(test, Status.FAILED, inputs, null,
                    List.of(new Check("GRAPH", Status.FAILED, invalid.getMessage())), null, null);
        }
        // 检索前后核对资料版本，管理员同步变更不能变成学生的判题失败。
        if (!pinned(settings)) return unavailable(test, inputs, "绑定的判题资料版本不可用或已变化");
        String answer;
        KnowledgeQaRules.Result checks;
        try {
            authorization.authorize(user, graph);
            var result = engine.execute(graph, inputs, user, task, retrievalId, Duration.ofSeconds(65), attempt);
            if (!result.succeeded()) return unavailable(test, inputs, "问答运行未确认完成");
            if (!pinned(settings)) return unavailable(test, inputs, "运行期间判题资料版本发生变化");
            answer = result.output("answer");
            checks = KnowledgeQaRules.assess(test, answer, result.retrieval(), settings.datasetId());
        } catch (MeetingNotesEvaluationRunner.CapacityUnavailable busy) {
            throw busy;
        } catch (RuntimeException unavailable) {
            return unavailable(test, inputs, "判题资料或运行服务暂不可用");
        }
        if (checks.status() != Status.PASSED) {
            String reason = checks.status() == Status.ERROR ? "检索证据暂不可核验" : null;
            return result(test, checks.status(), inputs, answer, checks.checks(), reason, checks.evidence());
        }
        return result(test, Status.PENDING, inputs, answer, checks.checks(), null, checks.evidence());
    }

    Case grade(GradingWork work, KnowledgeQaGradingConfig settings, UUID student, KnowledgeQaEngine.CaseAttempt attempt) {
        try {
            authorization.authorizeDataset(student, settings.datasetId());
            if (!pinned(settings)) return work.unavailable("原评分资料版本暂不可用");
        } catch (RuntimeException unavailable) {
            return work.unavailable("原评分资料权限暂无法确认");
        }
        var answer = work.answer();
        var test = settings.cases().get(attempt.index());
        return work.verdict(judge.assess(settings, test, answer.output(), answer.evidence()));
    }

    private boolean pinned(KnowledgeQaGradingConfig settings) {
        try {
            return settings.datasetRevision() != null
                    && settings.datasetRevision().equals(knowledge.getGradingCorpusRevision(settings.datasetId()));
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static GradingWork unavailable(KnowledgeQaGradingConfig.Case test, Map<String, String> inputs, String reason) {
        return result(test, Status.ERROR, inputs, null, List.of(), reason, null);
    }

    private static GradingWork result(KnowledgeQaGradingConfig.Case test, Status status, Map<String, String> inputs,
                                      String answer, List<Check> checks, String reason, List<Evidence> evidence) {
        String bounded = answer == null || answer.length() <= 8000 ? answer : answer.substring(0, 8000);
        return new GradingWork(new Case(test.name(), status, inputs, bounded, checks, reason, evidence, null,
                test.referenceText(), test.expectedFacts(), test.citation()), List.of());
    }
}
