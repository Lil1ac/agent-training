package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.MeetingNotesGradingConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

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
        var task = tasks.getTaskById(taskId);
        if (task == null) throw new BusinessException(404, "任务不存在");
        if (Boolean.TRUE.equals(task.getGenericGradingEnabled())) {
            return new Summary(Status.NOT_SUBMITTED, null, List.of(), null, null, Kind.GENERIC, null);
        }
        if (Boolean.TRUE.equals(task.getKnowledgeQaGradingEnabled())) {
            return new Summary(Status.NOT_SUBMITTED, null, List.of(), null, null, Kind.KNOWLEDGE_QA, null);
        }
        return Summary.empty(Boolean.TRUE.equals(task.getMeetingNotesGradingEnabled()) ? Status.NOT_SUBMITTED : Status.DISABLED);
    }

    public Detail teacher(UUID submission) {
        requireSubmission(submission);
        var evaluation = evaluations.find(submission);
        if (evaluation == null) return new Detail(Status.DISABLED, submission, List.of(), null, null,
                List.of(), null, null, null);
        var summary = summary(submission, evaluation, false);
        return new Detail(summary.status(), submission, summary.checks(), summary.passedCases(),
                summary.totalCases(), evaluation.cases(), evaluation.reason(), evaluation.reviewReason(), evaluation.reviewerId(),
                summary.kind(), summary.studentFeedback());
    }

    public Detail review(UUID submission, UUID reviewer, Boolean passed, String reason) {
        return review(submission, reviewer, passed, reason, null);
    }

    public Detail review(UUID submission, UUID reviewer, Boolean passed, String reason, List<CaseReview> caseReviews) {
        return review(submission, reviewer, passed, reason, caseReviews, null);
    }

    public Detail review(UUID submission, UUID reviewer, Boolean passed, String reason, List<CaseReview> caseReviews,
                         String studentFeedback) {
        requireSubmission(submission);
        if (passed == null || reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessException(400, "请选择复核结果并填写理由，理由最多 1000 字");
        }
        if (studentFeedback != null && studentFeedback.length() > 1000) {
            throw new BusinessException(400, "给学生的反馈最多 1000 字");
        }
        String feedback = studentFeedback == null || studentFeedback.isBlank() ? null : studentFeedback.strip();
        var evaluation = evaluations.find(submission);
        if (evaluation == null || evaluation.status() != Status.REVIEW_REQUIRED) {
            throw reviewConflict();
        }
        boolean updated;
        if (evaluation.kind() != Kind.MEETING_NOTES) {
            var cases = confirmCases(evaluation.cases(), caseReviews);
            boolean canPass = evaluation.totalCases() != null && cases.size() == evaluation.totalCases()
                    && cases.stream().allMatch(item -> item.status() == Status.PASSED);
            boolean canFail = cases.stream().anyMatch(item -> item.status() == Status.FAILED);
            if (!canPass && !canFail) {
                throw new BusinessException(409, "仍有未能核验的正式用例，暂不能给出评测结论");
            }
            if (passed && !canPass) {
                throw new BusinessException(400, "只有正式用例全部可核验且语义项均通过时，才能确认通过");
            }
            if (!passed && !canFail) throw new BusinessException(400, "最终结论与逐项复核结果不一致");
            Status verdict = canPass ? Status.PASSED : Status.FAILED;
            updated = evaluations.reviewWithCases(submission, evaluation.kind(), reviewer, verdict, reason.strip(),
                    cases, evaluation.rawCases(), feedback);
        } else {
            updated = evaluations.review(submission, reviewer, passed ? Status.PASSED : Status.FAILED, reason.strip(), feedback);
        }
        if (!updated) throw reviewConflict();
        return teacher(submission);
    }

    private static BusinessException reviewConflict() {
        // 旧页面重提和两个事务同时通过预检都应提示回读同一答卷。
        return BusinessException.conflict("evaluation_review_conflict", "判题状态已更新，本次复核未保存。");
    }

    public Detail retryKnowledgeQaCase(UUID submission, int caseIndex) {
        requireSubmission(submission);
        var evaluation = evaluations.find(submission);
        if (evaluation == null || evaluation.kind() == Kind.MEETING_NOTES || evaluation.status() != Status.REVIEW_REQUIRED
                || evaluation.totalCases() == null || evaluation.cases().size() != evaluation.totalCases()) {
            throw new BusinessException(409, "当前交卷暂无可重试的用例");
        }
        if (caseIndex < 0 || caseIndex >= evaluation.cases().size()) {
            throw new BusinessException(400, "用例编号无效");
        }
        Case result = evaluation.cases().get(caseIndex);
        if (result.status() != Status.REVIEW_REQUIRED || Boolean.TRUE.equals(result.requiresReview())) {
            throw new BusinessException(409, "只有运行或检索证据暂不可核验的用例可以重试");
        }

        // 原用例结果参与条件更新，避免并发复核或旧请求覆盖已更新的结果。
        boolean queued = evaluation.kind() == Kind.KNOWLEDGE_QA
                ? evaluations.retryKnowledgeQaCase(submission, caseIndex, evaluation.rawCases())
                : evaluations.retryCase(submission, Kind.GENERIC, caseIndex, evaluation.rawCases());
        if (!queued) {
            throw new BusinessException(409, "判题状态已更新，请刷新后查看");
        }
        return new Detail(Status.PENDING, submission, List.of(), null, null, evaluation.cases(), null, null, null,
                evaluation.kind(), null);
    }

    private static List<Case> confirmCases(List<Case> cases, List<CaseReview> requested) {
        var reviews = new LinkedHashMap<Integer, List<JudgmentReview>>();
        if (requested != null) for (CaseReview review : requested) {
            Integer index = review == null ? null : review.caseIndex();
            if (index == null || index < 0 || index >= cases.size() || review.judgments() == null
                    || !Boolean.TRUE.equals(cases.get(index).requiresReview())
                    || reviews.putIfAbsent(index, review.judgments()) != null) {
                throw new BusinessException(400, "复核用例无效或重复");
            }
        }
        var confirmed = new ArrayList<Case>(cases.size());
        for (int i = 0; i < cases.size(); i++) {
            Case result = cases.get(i);
            if (!Boolean.TRUE.equals(result.requiresReview())) {
                confirmed.add(result);
                continue;
            }
            if (result.judgments() == null || result.judgments().isEmpty()) {
                throw new BusinessException(409, "语义项记录不可用，请刷新后查看");
            }
            var expected = result.judgments().stream().map(Judgment::code).collect(Collectors.toUnmodifiableSet());
            var decisions = new LinkedHashMap<String, JudgmentReview>();
            for (JudgmentReview item : reviews.getOrDefault(i, List.of())) {
                if (item == null || item.code() == null || !expected.contains(item.code()) || item.passed() == null
                        || decisions.putIfAbsent(item.code(), item) != null) {
                    throw new BusinessException(400, "语义项复核无效或重复");
                }
            }
            if (decisions.size() != expected.size()) {
                throw new BusinessException(400, "请确认每个需复核用例的全部语义项");
            }
            confirmed.add(result.confirm(result.judgments().stream()
                    .map(judgment -> confirmJudgment(judgment, decisions.get(judgment.code()))).toList()));
        }
        return List.copyOf(confirmed);
    }

    private static Judgment confirmJudgment(Judgment original, JudgmentReview review) {
        Status verdict = review.passed() ? Status.PASSED : Status.FAILED;
        // 以落库的模型建议为准。模型未给出可靠建议时，教师给出的是首个结论。
        boolean hasModelVerdict = original.status() == Status.PASSED || original.status() == Status.FAILED;
        if (!hasModelVerdict || original.status() == verdict) {
            return original.confirm(verdict, null);
        }
        String reason = review.overrideReason();
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            String label = original.label() == null ? original.code() : original.label();
            throw new BusinessException(400, "请填写评分项「" + label + "」的改判理由，最多 1000 字");
        }
        return original.confirm(verdict, reason.strip());
    }

    public Case preview(UUID teacher, Map<String, Object> graph, MeetingNotesGradingConfig.Case testCase) {
        if (graph == null || testCase == null || !boundedText(testCase.name(), 80)
                || !boundedText(testCase.topic(), 120) || !boundedText(testCase.decisions(), 2000)
                || !boundedText(testCase.actions(), 2000)) {
            throw new BusinessException(400, "请提供参考工作流及完整的会议纪要用例");
        }
        try {
            // 试判走相同的运行与检查逻辑，以临时任务作用域执行，不写入任何正式交卷。
            return runner.run(graph, testCase, teacher, UUID.randomUUID());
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
                Status status = judgment.confirmedStatus();
                if (status == null && (!studentView || kind != Kind.GENERIC)) continue;
                var confirmed = studentView && kind == Kind.GENERIC
                        ? genericStudentCheck(status == null ? Status.REVIEW_REQUIRED : status, true)
                        : new Check(judgment.code(), status, kind == Kind.GENERIC ? "教师已确认语义项" : reviewLabel(judgment.code()),
                                judgment.label());
                checks.merge(confirmed.code(), confirmed, MeetingNotesEvaluationService::moreSevere);
            }
        }
        if (studentView && kind == Kind.KNOWLEDGE_QA) {
            // 学生只需要知道检索未能完整核验，逐用例诊断由教师查看。
            checks.computeIfPresent("RETRIEVAL", (code, check) -> check.status() == Status.REVIEW_REQUIRED
                    ? new Check(code, Status.REVIEW_REQUIRED, "部分检索证据暂不可核验，请等待教师处理") : check);
        }
        int passed = (int) evaluation.cases().stream().filter(result -> result.status() == Status.PASSED).count();
        // 内部意见可能包含隐藏用例，历史答卷也不能用 reviewReason 回填学生反馈。
        boolean finalVerdict = evaluation.status() == Status.PASSED || evaluation.status() == Status.FAILED;
        return new Summary(evaluation.status(), submission, List.copyOf(checks.values()), passed, evaluation.totalCases(),
                kind, finalVerdict ? evaluation.studentFeedback() : null);
    }

    private static Check moreSevere(Check first, Check next) {
        if (next.status() == Status.FAILED) return next;
        if (first.status() == Status.PASSED && next.status() == Status.REVIEW_REQUIRED) return next;
        return first;
    }

    private static Check genericStudentCheck(Status status, boolean semantic) {
        String message = semantic
                ? switch (status) {
                    case PASSED -> "语义项已由教师确认通过";
                    case FAILED -> "有语义项未通过教师复核";
                    default -> "语义项待教师复核";
                }
                : switch (status) {
                    case PASSED -> "已通过输出规则检查";
                    case FAILED -> "输出未满足部分规则要求";
                    default -> "部分规则的证据暂不可核验";
                };
        return new Check(semantic ? "SEMANTIC" : "RULES", status, message);
    }

    private static String reviewLabel(String code) {
        return switch (code) {
            case "CORRECTNESS" -> "结论和边界条件";
            case "COMPLETENESS" -> "答案要点覆盖";
            default -> "回答与资料依据";
        };
    }
}
