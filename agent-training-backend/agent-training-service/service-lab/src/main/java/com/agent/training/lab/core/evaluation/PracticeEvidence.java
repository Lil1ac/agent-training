package com.agent.training.lab.core.evaluation;

import com.agent.training.lab.common.runtime.student.GradingUsage;
import com.agent.training.common.workflow.plan.PracticeWorld;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.PracticeProblem;

import java.util.ArrayList;
import java.util.List;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

/** 行为判题以实际执行为准。学生可以更换节点 ID、画布结构或没有被激活的分支。 */
final class PracticeEvidence {
    private PracticeEvidence() {}

    static List<Check> checks(PracticeProblem.Settings limits, GenericGradingConfig.Case test,
                              GradingUsage.Snapshot usage) {
        return checks(limits, test, usage, null);
    }

    static List<Check> checks(PracticeProblem.Settings limits, GenericGradingConfig.Case test,
                              GradingUsage.Snapshot usage, PracticeWorld world) {
        if (limits == null) return List.of();
        if (usage == null) return List.of(new Check("OJ:usage", Status.ERROR, "运行用量未能确认"));
        var checks = new ArrayList<Check>();
        if (test.scenario() != null) {
            if (world == null) return List.of(new Check("OJ:state", Status.ERROR, "模拟环境证据缺失"));
            if (test.scenario().stateful()) {
                boolean correct = world.stateMatches();
                checks.add(new Check("OJ:state", correct ? Status.PASSED : Status.FAILED,
                        correct ? "最终状态符合目标" : "请检查操作对象、重复写入和其他记录的变化"));
            }
            if (test.scenario().evidence()) {
                boolean correct = world.evidenceMatches();
                checks.add(new Check("OJ:source", correct ? Status.PASSED : Status.FAILED,
                        correct ? "工具查询与任务目标一致" : "缺少针对目标的工具证据，请核对实参及前一步的查询结果"));
            }
        }
        limit(checks, "steps", "执行步数", usage.steps(), limits.maxSteps());
        limit(checks, "models", "模型调用", usage.models(), limits.maxModels());
        if (limits.maxTokens() != null) {
            // 统计学生图的实际调用，语义评分和错误解法测试不计入预算。无用量回执不能视为零消耗。
            boolean over = usage.inputTokens() > (long) limits.maxTokens() - usage.outputTokens();
            if (!over && usage.measuredModels() != usage.models()) {
                checks.add(new Check("OJ:tokens", Status.ERROR, "部分模型调用缺少 Token 用量，暂时无法核验"));
            } else {
                checks.add(new Check("OJ:tokens", over ? Status.FAILED : Status.PASSED, "输入 " + usage.inputTokens()
                        + "，输出 " + usage.outputTokens() + "，合计上限 " + limits.maxTokens() + " Token"));
            }
        }
        limit(checks, "tools", "工具调用", usage.tools(), limits.maxTools());
        limit(checks, "time", "执行毫秒数", usage.millis(), limits.maxMillis());
        if (test.dialogue()!=null) {
            boolean used=usage.actions().contains("memory");
            checks.add(new Check("OJ:memory",used?Status.PASSED:Status.FAILED,used?
                    "最后一轮启用了历史对话":"请在实际作答的模型或智能体中启用历史对话轮数"));
            for(int i=1;i<=test.dialogue().size();i++) if(usage.actions().contains("dialogue-failed:"+i))
                checks.add(new Check("OJ:dialogue",Status.FAILED,"第 "+i+" 轮的回答与要求不一致"));
        }
        String action = test.action();
        if (action != null) {
            boolean ok;
            if (action.startsWith("tools:")) {
                var sequence = usage.path().stream().filter(name -> usage.actions().contains("tool:" + name)).toList();
                ok = sequence.equals(List.of(action.substring(6).split(",")));
            } else {
                // 工具节点和智能体调用共用实际次数，仅为智能体授权工具不计入。
                ok = switch (action) {
                    case "any-tool" -> usage.tools() > 0;
                    case "no-tool" -> usage.tools() == 0;
                    default -> usage.actions().contains(action);
                };
            }
            checks.add(new Check("OJ:action", ok ? Status.PASSED : Status.FAILED,
                    ok ? "符合行为要求" : "teamwork".equals(action) ? "请让下游智能体读取上游智能体的实际文本输出" : "loop".equals(action) ? "循环需要满足退出条件或显式退出" : "未满足用例要求的动作"));
        }
        if (test.exactTools() != null) {
            checks.add(new Check("OJ:exact", usage.tools() == test.exactTools() ? Status.PASSED : Status.FAILED,
                    "应调用工具 " + test.exactTools() + " 次，实际 " + usage.tools() + " 次"));
        }
        checks.add(new Check("OJ:path", Status.PASSED, String.join(" → ", usage.path())));
        return checks;
    }

    private static void limit(List<Check> checks, String code, String label, long value, Integer max) {
        checks.add(new Check("OJ:" + code, max != null && value > max ? Status.FAILED : Status.PASSED,
                label + " " + value + (max == null ? "" : "（上限 " + max + "）")));
    }
}
