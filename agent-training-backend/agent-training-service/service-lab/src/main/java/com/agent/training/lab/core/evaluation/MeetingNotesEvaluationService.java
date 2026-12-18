package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.lab.exam.ExamWorkspace;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.MeetingNotesGradingConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

@Service
@RequiredArgsConstructor
public class MeetingNotesEvaluationService {
    private final MeetingNotesEvaluationStore evaluations;
    private final WorkflowRunStore runs;
    private final StudentTaskProgressService progress;
    private final TaskClient tasks;
    private final MeetingNotesEvaluationRunner runner;

    public Summary student(UUID user, UUID taskId) {
        var state = progress.get(user, taskId, "standard");
        UUID submission = state == null ? null : state.getSubmittedRunId();
        if (submission != null) {
            // 交卷须属于当前学生、任务和模式。学生摘要只含规则汇总与教师明确发布的反馈。
            var evidence = runs.findSubmission(submission);
            if (evidence == null || !user.equals(evidence.submission().userId())
                    || !taskId.equals(evidence.submission().taskId()) || !"standard".equals(evidence.submission().mode())) {
                throw new BusinessException(404, "未找到该交卷记录");
            }
            var evaluation = evaluations.find(submission);
            return evaluation == null ? Summary.empty(Status.DISABLED) : summary(submission, evaluation, true);
        }
        var task = ExamWorkspace.resolve(taskId, () -> tasks.getTaskById(taskId));
        if (task == null) throw new BusinessException(404, "任务不存在");
        if (Boolean.TRUE.equals(task.getGenericGradingEnabled())) {
            return new Summary(Status.NOT_SUBMITTED, null, List.of(), null, null, Kind.GENERIC, null);
        }
        if (Boolean.TRUE.equals(task.getKnowledgeQaGradingEnabled())) {
            return new Summary(Status.NOT_SUBMITTED, null, List.of(), null, null, Kind.KNOWLEDGE_QA, null);
        }
        return Summary.empty(Boolean.TRUE.equals(task.getMeetingNotesGradingEnabled()) ? Status.NOT_SUBMITTED : Status.DISABLED);
    }

    public Summary studentSubmission(UUID user, UUID submission) {
        var evidence = runs.findSubmission(submission);
        if (evidence == null || !user.equals(evidence.submission().userId())) {
            throw new BusinessException(404, "未找到该交卷记录");
        }
        var state = evaluations.find(submission);
        return state == null ? Summary.empty(Status.DISABLED) : summary(submission, state, true);
    }

    public Detail teacher(UUID submission) {
        requireSubmission(submission);
        var evaluation = evaluations.find(submission);
        if (evaluation == null) return new Detail(Status.DISABLED, submission, List.of(), null, null,
                List.of(), null, null, null);
        var summary = summary(submission, evaluation, false);
        var cases = evaluation.cases();
        if (evaluation.status() == Status.ERROR && evaluation.kind() != Kind.MEETING_NOTES) {
            var saved = evaluations.gradingCases(submission);
            cases = IntStream.range(0, cases.size())
                    .mapToObj(i -> evaluation.cases().get(i).withRetryMode(saved.contains(i))).toList();
        }
        return new Detail(summary.status(), submission, summary.checks(), summary.passedCases(),
                summary.totalCases(), cases, evaluation.reason(), evaluation.reviewReason(), evaluation.reviewerId(),
                summary.kind(), summary.studentFeedback());
    }

    public Detail retryCase(UUID submission, int caseIndex) {
        requireSubmission(submission);
        var evaluation = evaluations.find(submission);
        if (evaluation == null || evaluation.kind() == Kind.MEETING_NOTES || evaluation.status() != Status.ERROR
                || evaluation.totalCases() == null || evaluation.cases().size() != evaluation.totalCases()) {
            throw new BusinessException(409, "当前交卷暂无可重试的用例");
        }
        if (caseIndex < 0 || caseIndex >= evaluation.cases().size()) {
            throw new BusinessException(400, "用例编号无效");
        }
        Case result = evaluation.cases().get(caseIndex).withRetryMode(evaluations.gradingCases(submission).contains(caseIndex));
        if (result.retryMode() == RetryMode.UNAVAILABLE) {
            throw new BusinessException(409, "缺少原始评分材料，无法重评该用例");
        }
        if (result.status() != Status.ERROR) {
            throw new BusinessException(409, "只有评测异常的用例可以重试");
        }

        // 原用例结果参与条件更新，防止并发重跑或旧请求覆盖已更新的结果。
        boolean queued = evaluations.retryCase(submission, evaluation.kind(), caseIndex, evaluation.rawCases());
        if (!queued) {
            throw new BusinessException(409, "判题状态已更新，请刷新后查看");
        }
        return new Detail(Status.PENDING, submission, List.of(), null, null, evaluation.cases(), null, null, null,
                evaluation.kind(), null);
    }

    public Case preview(UUID teacher, Map<String, Object> graph, MeetingNotesGradingConfig.Case testCase) {
        if (graph == null || testCase == null || !boundedText(testCase.name(), 80)
                || !boundedText(testCase.topic(), 120) || !boundedText(testCase.decisions(), 2000)
                || !boundedText(testCase.actions(), 2000)) {
            throw new BusinessException(400, "请提供参考工作流及完整的会议纪要用例");
        }
        try {
            // 试判走相同的运行与检查逻辑，以临时任务作用域执行，不写入任何正式交卷。
            return runner.preview(graph, testCase, teacher, UUID.randomUUID());
        } catch (MeetingNotesEvaluationRunner.CapacityUnavailable busy) {
            throw new BusinessException(429, "运行服务正在处理其他请求，请稍后试判");
        }
    }

    private static boolean boundedText(String value, int maxLength) {
        return value != null && !value.isBlank() && value.length() <= maxLength;
    }

    private void requireSubmission(UUID submission) {
        if (runs.findSubmission(submission) == null) throw new BusinessException(404, "未找到该交卷记录");
    }

    private static Summary summary(UUID submission, MeetingNotesEvaluationStore.State evaluation, boolean studentView) {
        Kind kind = evaluation.kind() == Kind.MEETING_NOTES ? null : evaluation.kind();
        if (evaluation.status() == Status.PENDING || evaluation.status() == Status.RUNNING) {
            return new Summary(evaluation.status(), submission, List.of(), null, null, kind, null);
        }
        var checks = new LinkedHashMap<String, Check>();
        for (var result : evaluation.cases()) {
            for (var check : result.checks()) {
                var visible = studentView && kind == Kind.GENERIC ? genericStudentCheck(check.status(), false) : check;
                checks.merge(visible.code(), visible, MeetingNotesEvaluationService::moreSevere);
            }
            if (result.judgments() != null) for (var judgment : result.judgments()) {
                // 保留已结算历史答卷的原结论，新答卷直接使用自动评分。
                Status status = judgment.confirmedStatus() == null ? judgment.status() : judgment.confirmedStatus();
                var visible = studentView && kind == Kind.GENERIC
                        ? genericStudentCheck(status, true)
                        : new Check(judgment.code(), status, kind == Kind.GENERIC ? "语义评分" : criterionLabel(judgment.code()),
                                judgment.label());
                checks.merge(visible.code(), visible, MeetingNotesEvaluationService::moreSevere);
            }
        }
        if (studentView && kind == Kind.KNOWLEDGE_QA) {
            // 学生只需要知道检索未能完整核验，逐用例诊断由教师查看。
            checks.computeIfPresent("RETRIEVAL", (code, check) -> check.status() == Status.ERROR
                    ? new Check(code, Status.ERROR, "部分检索证据暂不可核验") : check);
        }
        int passed = (int) evaluation.cases().stream().filter(result -> result.status() == Status.PASSED).count();
        // 内部意见可能包含隐藏用例，历史答卷也不能用 reviewReason 回填学生反馈。
        boolean finalVerdict = evaluation.status() == Status.PASSED || evaluation.status() == Status.FAILED;
        return new Summary(evaluation.status(), submission, List.copyOf(checks.values()), passed, evaluation.totalCases(),
                kind, finalVerdict ? evaluation.studentFeedback() : null);
    }

    private static Check moreSevere(Check first, Check next) {
        if (next.status() == Status.FAILED) return next;
        if (first.status() == Status.PASSED && next.status() == Status.ERROR) return next;
        return first;
    }

    private static Check genericStudentCheck(Status status, boolean semantic) {
        String message = semantic
                ? switch (status) {
                    case PASSED -> "语义评分通过";
                    case FAILED -> "部分语义项未通过";
                    default -> "部分语义项暂无法评分";
                }
                : switch (status) {
                    case PASSED -> "已通过输出规则检查";
                    case FAILED -> "输出未满足部分规则要求";
                    default -> "部分规则的证据暂不可核验";
                };
        return new Check(semantic ? "SEMANTIC" : "RULES", status, message);
    }

    private static String criterionLabel(String code) {
        return switch (code) {
            case "CORRECTNESS" -> "结论和边界条件";
            case "COMPLETENESS" -> "答案要点覆盖";
            default -> "回答与资料依据";
        };
    }
}
