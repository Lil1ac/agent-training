package com.agent.training.lab.core.evaluation;

import com.agent.training.common.workflow.plan.ToolCatalog;
import com.agent.training.common.workflow.plan.TrajectorySpec;
import com.agent.training.lab.common.runtime.student.AgentEvidence;
import com.agent.training.task.dto.GenericGradingConfig;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

final class TrajectoryJudge {
    private TrajectoryJudge() {}

    static Check assess(GenericGradingConfig.Check rule, TrajectorySpec spec, AgentEvidence trace, JsonNode answer) {
        if (trace == null) return GenericEvaluationRules.check(rule, Status.ERROR, "未取得 Agent 轨迹");
        var names = trace.calls().stream().map(call -> call.name() + (ToolCatalog.external(call.name()) ? "（模拟）" : ""))
                .collect(Collectors.joining(" → "));
        var summary = "。共 " + trace.decisions() + " 轮，" + (names.isEmpty() ? "无工具调用" : names)
                + "，" + (trace.totalTokens() == null ? "用量未知" : trace.totalTokens() + " tokens");
        String failure = null;
        int selected = -1;
        if (spec.maxCalls() != null && trace.calls().size() > spec.maxCalls()) {
            failure = "超过工具调用上限";
        } else if (trace.calls().stream().anyMatch(call -> call.result().path("unmatched").asBoolean())) {
            failure = "第三方工具参数未命中模拟响应";
        } else {
            for (int index = 0; index < spec.paths().size(); index++) {
                var path = spec.paths().get(index);
                if (spec.maxCalls() == null && path.size() != trace.calls().size()) continue;
                if (matches(path, trace.calls(), answer.asText(), true)) {
                    selected = index;
                    break;
                }
                if (matches(path, trace.calls(), answer.asText(), false)) failure = "答案未引用指定工具的实际结果";
            }
            if (selected < 0 && failure == null) failure = "调用顺序或参数与允许的路径不匹配";
        }
        if (failure == null && spec.maxTokens() != null) {
            if (trace.totalTokens() == null) {
                return GenericEvaluationRules.check(rule, Status.ERROR, "模型用量不完整，无法判断是否超限" + summary);
            }
            if (trace.totalTokens() > spec.maxTokens()) failure = "超过模型令牌上限";
        }
        // 持久化最小诊断，不保存模型思考、参数、提示词和模拟返回正文。补评直接沿用这份结论。
        return failure == null ? GenericEvaluationRules.check(rule, Status.PASSED, "符合路径 " + (selected + 1) + summary)
                : GenericEvaluationRules.check(rule, Status.FAILED, failure + summary);
    }

    private static boolean matches(List<TrajectorySpec.Action> path, List<AgentEvidence.Call> calls,
                                   String answer, boolean citations) {
        // 显式给出 maxCalls 时允许额外步骤，但不能逆序或遗漏关键动作。
        int next = 0;
        for (var call : calls) {
            var step = path.get(next);
            if (!step.accepts(call.name(), call.arguments())) continue;
            if (citations && step.cite() != null && !contains(answer, call.result().path(step.cite()))) return false;
            if (++next == path.size()) return true;
        }
        return false;
    }

    private static boolean contains(String answer, JsonNode result) {
        if (result.isTextual()) return !result.asText().isBlank() && answer.contains(result.asText());
        if (!result.isNumber()) return false;
        // 2 不能命中 12、-2 和 2.5。按十进制比较，允许尾随零和科学计数法。
        var numbers = Pattern.compile("[-+]?\\d+(?:\\.\\d+)?(?:[eE][-+]?\\d+)?").matcher(answer);
        while (numbers.find()) {
            if (numbers.end() - numbers.start() > 128) continue;
            try {
                if (new java.math.BigDecimal(numbers.group()).compareTo(result.decimalValue()) == 0) return true;
            } catch (NumberFormatException ignored) {
                // 无效指数值不能用作有效引文。
            }
        }
        return false;
    }
}
