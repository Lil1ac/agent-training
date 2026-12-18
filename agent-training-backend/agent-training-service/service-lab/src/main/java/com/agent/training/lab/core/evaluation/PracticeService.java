package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.PracticeProblem;
import com.agent.training.task.dto.TaskDTO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

@Service
@RequiredArgsConstructor
public class PracticeService {
    private final TaskClient tasks;
    private final StudentTaskProgressService progress;
    private final WorkflowRunStore runs;
    private final PracticeStore store;
    private final MeetingNotesEvaluationStore evaluations;
    private final GenericEvaluationRunner runner;
    private final ObjectMapper json;
    private final TransactionTemplate transactions;

    public record Answer(UUID versionId, UUID runId, String source, Map<String, Object> graph) {}
    public record Outcome(int index, int weight, String status, PracticeProblem.Sample sample,
                          String output, List<Check> checks, com.agent.training.lab.common.runtime.student.GradingUsage.Snapshot usage) {}
    public record Report(PracticeStore.Attempt attempt, List<Outcome> cases, JsonNode graph, UUID previousId) {}
    private record Published(TaskDTO task, GenericGradingConfig rules) {}

    private Published publication(UUID taskId, Answer answer) {
        if (answer == null || answer.versionId() == null || answer.graph() == null) {
            throw new BusinessException(400, "缺少题目版本或工作流");
        }
        var task = tasks.getTaskById(taskId);
        if (task == null || !taskId.equals(task.getId()) || !"PUBLISHED".equals(task.getPublishStatus())
                || task.getPractice() == null || !Boolean.TRUE.equals(task.getGenericGradingEnabled())) {
            throw new BusinessException(404, "题目不存在或已下架");
        }
        if (!answer.versionId().equals(task.getPublishedVersionId())) {
            throw new BusinessException(409, "题目已更新，请回到题面查看新版本");
        }
        var config = tasks.getGenericGrading(taskId, task.getPublishedVersionId());
        if (config == null || !task.getPractice().equals(PracticeProblem.from(config))) {
            throw new BusinessException(409, "题面和判题版本无法核对");
        }
        return new Published(task, config);
    }

    public UUID submit(UUID user, UUID taskId, Answer answer) {
        var paper = publication(taskId, answer);
        if (answer.runId() == null || !("blank".equals(answer.source()) || "starter".equals(answer.source()))) {
            throw new BusinessException(400, "请选择作答起点并完整运行当前画布");
        }
        var task = paper.task();
        var rules = paper.rules();
        var ticket = new PracticeStore.Ticket(rules.practice().code(), task.getName(), answer.source(),
                rules.cases().stream().map(GenericGradingConfig.Case::points).toList(), task.getPractice().samples());
        String graph = json.valueToTree(answer.graph()).toString();
        // 远程版本读取在事务外。进度行锁与运行受理共用，锁内按同一图修订核对最近一次完整运行。
        return transactions.execute(tx -> {
            var saved = progress.getForUpdate(user, taskId, "experiment");
            if (saved == null || saved.getExamId() != null) throw new BusinessException(409, "请先完整运行当前画布");
            saved.requireTaskVersion(task);
            var run = runs.latestForGraph(saved);
            if (run == null || !run.id().equals(answer.runId()) || !user.equals(run.userId())
                    || !taskId.equals(run.taskId()) || !"experiment".equals(run.mode())
                    || !answer.versionId().equals(run.taskVersionId()) || run.status() != WorkflowRun.Status.SUCCEEDED
                    || run.baseRunId() != null || !runs.matchesSavedGraph(saved.getId(), graph)) {
                throw new BusinessException(409, "请用当前画布完整运行成功后再提交，增量试跑只用于调试");
            }
            // 不关闭实验进度。同一运行重复提交幂等，新运行产生一份独立的原卷。
            store.submit(run.id(), ticket);
            evaluations.enqueue(run.id(), Kind.GENERIC);
            return run.id();
        });
    }

    public Outcome sample(UUID user, UUID task, int index, Answer answer) {
        var paper = publication(task, answer);
        var sample = paper.task().getPractice().samples().stream().filter(s -> s.index() == index)
                .findFirst().orElseThrow(() -> new BusinessException(404, "公开样例不存在"));
        var test = paper.rules().cases().get(index);
        try {
            // 只允许服务端选择的公开用例，学生无法传入检查器或探测隐藏用例内容。
            var work = runner.prepare(answer.graph(), paper.rules(), test, user, task,
                    KnowledgeQaEngine.CaseAttempt.preview());
            var result = work.needsJudge() ? runner.grade(work, paper.rules(), test, user) : work.answer();
            return outcome(index, test.points(), sample, result);
        } catch (MeetingNotesEvaluationRunner.CapacityUnavailable busy) {
            throw new BusinessException(429, "当前评测繁忙，请稍后再试");
        }
    }

    public Report report(UUID user, UUID run) {
        var evidence = store.own(user, run);
        var ticket = evidence.ticket();
        var cases = IntStream.range(0, ticket.weights().size()).mapToObj(i -> {
            var sample = ticket.samples().stream().filter(s -> s.index() == i).findFirst().orElse(null);
            var result = i < evidence.results().size() ? evidence.results().get(i) : null;
            return outcome(i, ticket.weights().get(i), sample, result);
        }).toList();
        return new Report(evidence.attempt(), cases, evidence.graph(), store.previous(user, run));
    }

    static Outcome outcome(int index, int weight, PracticeProblem.Sample sample, Case result) {
        String status = result == null ? "PENDING" : result.status().name();
        // 隐藏用例连名称、规则标签和路径都不能外发。异常占位也不能误拼接其他用例。
        if (sample == null || result == null || !sample.inputs().equals(result.inputs())
                || !sample.name().equals(result.name())) {
            return new Outcome(index, weight, status, sample, null, List.of(), null);
        }
        var checks = result.checks().stream().map(check -> check.code().startsWith("OJ:") ? check
                : new Check("OUTPUT", check.status(), "GRAPH".equals(check.code()) ? check.message()
                    : check.status() == Status.PASSED ? "输出校验通过" : "请对照预期输出检查格式、内容或执行行为")).toList();
        return new Outcome(index, weight, status, sample, result.output(), checks, result.usage());
    }
}
