package com.agent.training.lab.core.evaluation;

import com.agent.training.resource.client.KnowledgeAccessClient;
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

    Case preview(Map<String, Object> frozen, GenericGradingConfig config, UUID teacher, UUID task) {
        var test = config.cases().get(0);
        var attempt = KnowledgeQaEngine.CaseAttempt.preview();
        var work = prepare(frozen, config, test, teacher, task, attempt);
        return work.needsJudge() ? grade(work, config, test, teacher) : work.answer();
    }

    GradingWork prepare(Map<String, Object> frozen, GenericGradingConfig config, GenericGradingConfig.Case test,
                        UUID user, UUID task, KnowledgeQaEngine.CaseAttempt attempt) {
        GenericEvaluationGraph.Prepared graph;
        try {
            graph = GenericEvaluationGraph.prepare(frozen, config.datasetId(), test.inputs(), mapper);
        } catch (IllegalArgumentException invalid) {
            return GradingWork.completed(new Case(test.name(), Status.FAILED, test.inputs(), null,
                    List.of(new Check("GRAPH", Status.FAILED, invalid.getMessage())), null));
        }

        var missing = test.checks().stream().filter(rule -> rule.output() != null
                        && !graph.availableOutputs().contains(rule.output()) || rule.retrievalNodeId() != null
                        && !graph.retrievalIds().contains(rule.retrievalNodeId()))
                .map(rule -> GenericEvaluationRules.check(rule, Status.FAILED, "缺少配置所需的输出或检索节点")).toList();
        if (!missing.isEmpty()) {
            return GradingWork.completed(new Case(test.name(), Status.FAILED, test.inputs(), null, missing, null));
        }

        KnowledgeQaEngine.EvidenceResult run;
        try {
            if (!pinned(config, graph)) return unavailable(test, "绑定的判题资料版本不可用或已变化");
            authorization.authorize(user, graph.graph());
            run = engine.executeWithEvidence(graph.graph(), test.inputs(), user, task, graph.retrievalIds(), Duration.ofSeconds(65), attempt);
            if (!run.succeeded()) return unavailable(test, "工作流运行终态未能确认");
            if (!pinned(config, graph)) return unavailable(test, "运行期间判题资料版本发生变化");
        } catch (MeetingNotesEvaluationRunner.CapacityUnavailable busy) {
            throw busy;
        } catch (RuntimeException failure) {
            return unavailable(test, "判题资料或运行服务暂不可用");
        }
        return evaluate(config, test, run.terminal().path("outputs"), run.retrievals());
    }

    private GradingWork evaluate(GenericGradingConfig config, GenericGradingConfig.Case test, JsonNode outputs,
                                 Map<String, JsonNode> sources) {
        var checks = new ArrayList<Check>();
        var items = new ArrayList<GenericEvaluationJudge.Item>();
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
                checks.add(GenericEvaluationRules.check(rule, Status.ERROR, "检索证据暂不可核验"));
                continue;
            }
            items.add(new GenericEvaluationJudge.Item(rule.id(), rule.criterion(), rule.referenceText(),
                    GenericEvaluationRules.studentText(target.value()), retrieved));
        }
        // 规则检查失败或证据缺失时，无需再调用评分模型。
        boolean failed = checks.stream().anyMatch(check -> check.status() == Status.FAILED);
        boolean uncertain = checks.stream().anyMatch(check -> check.status() == Status.ERROR);
        String output = displayOutputs(outputs);
        var excerpts = evidence.stream().limit(10).toList();
        if (failed || uncertain || items.isEmpty()) {
            return GradingWork.completed(new Case(test.name(), failed ? Status.FAILED : uncertain ? Status.ERROR : Status.PASSED,
                    test.inputs(), output, List.copyOf(checks), !failed && uncertain ? "部分检索证据暂不可核验" : null,
                    excerpts, null, null, null, null));
        }
        return new GradingWork(new Case(test.name(), Status.PENDING, test.inputs(), output, List.copyOf(checks),
                null, excerpts, null, null, null, null), List.copyOf(items));
    }

    Case grade(GradingWork work, GenericGradingConfig config, GenericGradingConfig.Case test,
               UUID student) {
        if (config.datasetId() != null) {
            try {
                authorization.authorizeDataset(student, config.datasetId());
                if (config.datasetRevision() == null ||
                        !config.datasetRevision().equals(knowledge.getGradingCorpusRevision(config.datasetId()))) {
                    return work.unavailable("原评分资料版本暂不可用");
                }
            } catch (RuntimeException unavailable) {
                return work.unavailable("原评分资料权限暂无法确认");
            }
        }
        var rules = new LinkedHashMap<String, GenericGradingConfig.Check>();
        test.checks().stream().filter(rule -> rule.type() == CheckType.SEMANTIC)
                .forEach(rule -> rules.put(rule.id(), rule));
        return work.verdict(judge.assess(config, work.answer().inputs(), work.items(), rules));
    }

    private boolean pinned(GenericGradingConfig config, GenericEvaluationGraph.Prepared graph) {
        return graph.retrievalIds().isEmpty() || config.datasetRevision() != null
                && config.datasetRevision().equals(knowledge.getGradingCorpusRevision(config.datasetId()));
    }

    private static GradingWork unavailable(GenericGradingConfig.Case test, String reason) {
        return GradingWork.completed(new Case(test.name(), Status.ERROR, test.inputs(), null, List.of(), reason));
    }

    private static String displayOutputs(JsonNode outputs) {
        if (outputs.isMissingNode()) return null;
        String text = outputs.size() == 1 ? GenericEvaluationRules.studentText(outputs.elements().next()) : outputs.toString();
        return text.length() <= 48_000 ? text : text.substring(0, 48_000);
    }
}
