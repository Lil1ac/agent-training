package com.agent.training.lab.core.evaluation;

import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.task.client.TaskClient;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Status;

@Component
@RequiredArgsConstructor
@Slf4j
public class MeetingNotesEvaluationWorker {
    private final MeetingNotesEvaluationStore evaluations;
    private final WorkflowRunStore runs;
    private final TaskClient tasks;
    private final MeetingNotesEvaluationRunner runner;
    private final KnowledgeQaEvaluationRunner knowledgeQa;
    private final GenericEvaluationRunner generic;
    private final ObjectMapper mapper;
    private final MeterRegistry metrics;

    @Scheduled(fixedDelayString = "${workflow.meeting-notes-evaluation.poll-ms:200}")
    public void poll() {
        // 成批补位；每次领取仍由 PG 独立核算所有实例的活跃数。
        for (int i = 0; i < 16; i++) {
            var claim = evaluations.claim();
            if (claim == null) return;
            dispatch(claim);
        }
    }

    private void dispatch(MeetingNotesEvaluationStore.Claim claim) {
        Mono.fromRunnable(() -> execute(claim)).subscribeOn(Schedulers.boundedElastic())
                .subscribe(ignored -> {}, failure -> {
                    log.warn("工作流判题异常 submittedRunId={}, cause={}", claim.id(), failure.getClass().getSimpleName());
                    try {
                        evaluations.finish(claim, Status.ERROR, "判题暂未能完成");
                    } catch (RuntimeException unavailable) {
                        // 恢复服务后由领取租约到期处理，未知终态不重复执行。
                        log.warn("无法保存判题终态 submittedRunId={}", claim.id());
                    }
                });
    }

    void execute(MeetingNotesEvaluationStore.Claim claim) {
        var submission = runs.forEvaluation(claim.id(), !claim.gradeOnly());
        if (submission == null || submission.taskVersionId() == null) {
            evaluations.finish(claim, Status.ERROR, "交卷版本或运行快照不可用");
            return;
        }
        KnowledgeQaEngine.CaseAttempt attempt;
        Map<String, Object> graph;
        try {
            // 评分重试只读取原卷，只有首次执行才读取冻结图和资源版本。
            var bindings = !claim.gradeOnly() ? mapper.readValue(submission.bindings(),
                    com.agent.training.lab.common.runtime.student.StudentWorkflowEngine.Bindings.class) : null;
            attempt = new KnowledgeQaEngine.CaseAttempt(claim.id(), claim.caseIndex(), claim.token(), bindings);
            graph = claim.gradeOnly() ? Map.of() : mapper.readValue(submission.graphData(), new TypeReference<>() {});
        } catch (java.io.IOException | IllegalArgumentException invalid) {
            evaluations.finish(claim, Status.ERROR, "交卷图无法读取");
            return;
        }
        try {
            if (claim.kind() == MeetingNotesEvaluation.Kind.GENERIC) {
                var config = tasks.getGenericGrading(submission.taskId(), submission.taskVersionId());
                if (config == null || config.schemaVersion() != 1 || !config.enabled() || config.cases() == null
                        || claim.caseIndex() >= config.cases().size()) {
                    evaluations.finish(claim, Status.ERROR, "该版本的正式用例不可用");
                    return;
                }
                var test = config.cases().get(claim.caseIndex());
                runGradedCase(claim, submission.taskVersionId(), config.cases().size(), config, GenericEvaluationJudge.PROMPT,
                        () -> generic.prepare(graph, config, test, submission.userId(), submission.taskId(), attempt),
                        work -> generic.grade(work, config, test, submission.userId()));
            } else if (claim.kind() == MeetingNotesEvaluation.Kind.KNOWLEDGE_QA) {
                var config = tasks.getKnowledgeQaGrading(submission.taskId(), submission.taskVersionId());
                if (config == null || !config.enabled() || config.cases() == null || claim.caseIndex() >= config.cases().size()) {
                    evaluations.finish(claim, Status.ERROR, "该版本的正式用例不可用");
                    return;
                }
                runGradedCase(claim, submission.taskVersionId(), config.cases().size(), config, KnowledgeQaJudge.PROMPT,
                        () -> knowledgeQa.prepare(graph, config, config.cases().get(claim.caseIndex()),
                                submission.userId(), submission.taskId(), attempt),
                        work -> knowledgeQa.grade(work, config, submission.userId(), attempt));
            } else {
                var config = tasks.getMeetingNotesGrading(submission.taskId(), submission.taskVersionId());
                if (config == null || !config.enabled() || config.cases() == null || claim.caseIndex() >= config.cases().size()) {
                    evaluations.finish(claim, Status.ERROR, "该版本的正式用例不可用");
                    return;
                }
                int total = config.cases().size();
                runPhase(claim, total, () -> evaluations.finishCase(claim,
                        runner.run(graph, config.cases().get(claim.caseIndex()), submission.userId(),
                                submission.taskId()), total));
            }
        } catch (MeetingNotesEvaluationRunner.CapacityUnavailable busy) {
            metrics.counter("lab.evaluation.capacity.refused").increment();
            // 容量拒绝明确发生在启动前，可以推迟同一用例。其余未知终态标记评测异常。
            evaluations.delay(claim);
        }
    }

    private void runGradedCase(MeetingNotesEvaluationStore.Claim claim, UUID version, int total,
                               Object config, String instructions, Supplier<GradingWork> prepare,
                               Function<GradingWork, MeetingNotesEvaluation.Case> grade) {
        String policy = evaluations.gradingPolicy(claim, config, instructions);
        if (claim.gradeOnly()) {
            // 阶段由数据库领取决定。旧材料缺失时也不能退回执行学生图。
            var saved = evaluations.readAnswer(claim, version, policy);
            if (saved.isEmpty()) {
                evaluations.finish(claim, Status.ERROR, "缺少原始评分材料，无法补评");
                return;
            }
            runPhase(claim, total, () -> evaluations.finishCase(claim, grade.apply(saved.orElseThrow()), total));
            return;
        }
        runPhase(claim, total, () -> {
            var work = prepare.get();
            if (work.needsJudge()) {
                evaluations.queueGrade(claim, version, policy, work);
            } else {
                evaluations.finishCase(claim, work.answer(), total);
            }
        });
    }

    private void runPhase(MeetingNotesEvaluationStore.Claim claim, int total, Runnable execute) {
        if (!evaluations.startCase(claim, total)) return;
        long start = System.nanoTime();
        try {
            execute.run();
        } finally {
            metrics.timer("lab.evaluation.case.duration", "kind", claim.kind().name(),
                    "phase", claim.gradeOnly() ? "GRADE" : "RUN")
                    .record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
        }
    }
}
