package com.agent.training.lab.core.evaluation;

import com.agent.training.dify.client.KnowledgeAccessClient;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.task.dto.GenericGradingConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;
import static com.agent.training.task.dto.GenericGradingConfig.CheckType;

@Component
@RequiredArgsConstructor
class GenericEvaluationRunner {
    private final KnowledgeAccessClient knowledge;
    private final WorkflowResourceAuthorization authorization;
    private final KnowledgeQaEngine engine;
    private final GenericEvaluationJudge judge;
    private final ObjectMapper mapper;

    Case run(Map<String, Object> frozen, GenericGradingConfig config, GenericGradingConfig.Case test,
             UUID user, UUID task) {
        GenericEvaluationGraph.Prepared graph;
        try {
            graph = GenericEvaluationGraph.prepare(frozen, config.datasetId(), test.inputs(), mapper);
        } catch (IllegalArgumentException invalid) {
            return new Case(test.name(), Status.FAILED, test.inputs(), null,
                    List.of(new Check("GRAPH", Status.FAILED, invalid.getMessage())), null);
        }

        var missing = test.checks().stream().filter(rule -> rule.output() != null
                        && !graph.availableOutputs().contains(rule.output()) || rule.retrievalNodeId() != null
                        && !graph.retrievalIds().contains(rule.retrievalNodeId()))
                .map(rule -> GenericEvaluationRules.check(rule, Status.FAILED, "缺少配置所需的输出或检索节点")).toList();
        if (!missing.isEmpty()) return new Case(test.name(), Status.FAILED, test.inputs(), null, missing, null);

        KnowledgeQaEngine.EvidenceResult run;
        try {
            if (!pinned(config, graph)) return unavailable(test, "绑定的课程资料版本不可用或已变化");
            authorization.authorize(user, graph.graph());
            run = engine.executeWithEvidence(graph.graph(), test.inputs(), user, task, graph.retrievalIds(), Duration.ofSeconds(65));
            if (!run.succeeded()) return unavailable(test, "工作流运行终态未能确认");
            if (!pinned(config, graph)) return unavailable(test, "运行期间课程资料版本发生变化");
        } catch (MeetingNotesEvaluationRunner.CapacityUnavailable busy) {
            throw busy;
        } catch (RuntimeException failure) {
            return unavailable(test, "课程资料或运行服务暂不可用");
        }
        return evaluate(config, test, run.terminal().path("outputs"), run.retrievals());
    }

    Case evaluate(GenericGradingConfig config, GenericGradingConfig.Case test, JsonNode outputs, Map<String, JsonNode> sources) {
        var checks = new ArrayList<Check>();
        var items = new ArrayList<GenericEvaluationJudge.Item>();
        var semanticRules = new LinkedHashMap<String, GenericGradingConfig.Check>();
        var evidence = new LinkedHashSet<Evidence>();
        for (var rule : test.checks()) {
            var retrieved = GenericEvaluationRules.evidence(sources, config.datasetId(), rule.retrievalNodeId(), rule.referenceText());
            if (retrieved != null) evidence.addAll(retrieved);
            if (rule.type() != CheckType.SEMANTIC) {
                checks.add(GenericEvaluationRules.deterministic(rule, outputs, sources, config.datasetId(), mapper));
                continue;
            }

            var target = GenericEvaluationRules.target(rule, outputs, mapper);
            if (!target.available()) {
                checks.add(GenericEvaluationRules.check(rule, Status.FAILED, target.error()));
                continue;
            }
            if (retrieved == null) {
                checks.add(GenericEvaluationRules.check(rule, Status.REVIEW_REQUIRED, "检索证据暂不可核验"));
                continue;
            }
            semanticRules.put(rule.id(), rule);
            items.add(new GenericEvaluationJudge.Item(rule.id(), rule.criterion(), rule.referenceText(),
                    GenericEvaluationRules.studentText(target.value()), retrieved));
        }
        // 明确的规则失败可直接解释；基础证据缺失由教师重试，语义评分不覆盖这两种状态。
        boolean failed = checks.stream().anyMatch(check -> check.status() == Status.FAILED);
        boolean uncertain = checks.stream().anyMatch(check -> check.status() == Status.REVIEW_REQUIRED);
        String output = displayOutputs(outputs);
        var excerpts = evidence.stream().limit(10).toList();
        if (failed || uncertain || items.isEmpty()) {
            return new Case(test.name(), failed ? Status.FAILED : uncertain ? Status.REVIEW_REQUIRED : Status.PASSED,
                    test.inputs(), output, List.copyOf(checks), !failed && uncertain ? "部分检索证据暂不可核验" : null,
                    excerpts, null, null, null, null, null);
        }
        var judgments = judge.assess(config, test.inputs(), items, semanticRules);
        return new Case(test.name(), Status.REVIEW_REQUIRED, test.inputs(), output, List.copyOf(checks),
                "语义项待教师逐项确认", excerpts, judgments, true, null, null, null);
    }

    private boolean pinned(GenericGradingConfig config, GenericEvaluationGraph.Prepared graph) {
        return graph.retrievalIds().isEmpty() || config.datasetRevision() != null
                && config.datasetRevision().equals(knowledge.getGradingCorpusRevision(config.datasetId()));
    }

    private static Case unavailable(GenericGradingConfig.Case test, String reason) {
        return new Case(test.name(), Status.REVIEW_REQUIRED, test.inputs(), null, List.of(), reason);
    }

    private static String displayOutputs(JsonNode outputs) {
        if (outputs.isMissingNode()) return null;
        String text = outputs.size() == 1 ? GenericEvaluationRules.studentText(outputs.elements().next()) : outputs.toString();
        return text.length() <= 48_000 ? text : text.substring(0, 48_000);
    }
}
