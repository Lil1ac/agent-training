package com.agent.training.lab.core.evaluation;

import java.util.List;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

/**
 * 规则检查可直接结束用例，也可交出一份待评作答。通用题的展示文本可能被截断，
 * 裁判使用的逐项输出和检索证据单独保存，禁止从展示结果反推。
 */
record GradingWork(Case answer, List<GenericEvaluationJudge.Item> items) {
    static GradingWork completed(Case result) {
        return new GradingWork(result, List.of());
    }

    GradingWork withUsage(com.agent.training.lab.common.runtime.student.GradingUsage.Snapshot usage) {
        return new GradingWork(answer.withUsage(usage), items);
    }

    boolean needsJudge() {
        return answer.status() == Status.PENDING;
    }

    Case unavailable(String reason) {
        return new Case(answer.name(), Status.ERROR, answer.inputs(), answer.output(), answer.checks(), reason,
                answer.evidence(), null, answer.referenceText(), answer.expectedFacts(), answer.referenceCitation(),
                RetryMode.GRADE, answer.usage());
    }

    Case verdict(List<Judgment> judgments) {
        Status status = automaticVerdict(judgments);
        return new Case(answer.name(), status, answer.inputs(), answer.output(), answer.checks(),
                status == Status.ERROR ? "语义评分暂无法完成" : null, answer.evidence(), judgments,
                answer.referenceText(), answer.expectedFacts(), answer.referenceCitation(),
                status == Status.ERROR ? RetryMode.GRADE : null, answer.usage());
    }
}
