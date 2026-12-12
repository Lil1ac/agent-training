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
import java.util.concurrent.TimeUnit;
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

    private void execute(MeetingNotesEvaluationStore.Claim claim) {
        var evidence = runs.findSubmission(claim.id());
        if (evidence == null || evidence.taskVersionId() == null || !"standard".equals(evidence.submission().mode())) {
            evaluations.finish(claim, Status.ERROR, "交卷版本或运行快照不可用");
            return;
        }
        var submission = evidence.submission();
        var attempt = new KnowledgeQaEngine.CaseAttempt(claim.id(), claim.caseIndex(), claim.token());
        Map<String, Object> graph;
        try {
            graph = mapper.readValue(evidence.graphData(), new TypeReference<>() {});
        } catch (java.io.IOException invalid) {
            evaluations.finish(claim, Status.ERROR, "交卷图无法读取");
            return;
        }
        try {
            if (claim.kind() == MeetingNotesEvaluation.Kind.GENERIC) {
                var config = tasks.getGenericGrading(submission.taskId(), evidence.taskVersionId());
                if (config == null || config.schemaVersion() != 1 || !config.enabled() || config.cases() == null
                        || claim.caseIndex() >= config.cases().size()) {
                    evaluations.finish(claim, Status.ERROR, "该版本的正式用例不可用");
                    return;
                }
                runCase(claim, config.cases().size(), () -> generic.run(graph, config, config.cases().get(claim.caseIndex()),
                        submission.userId(), submission.taskId(), attempt));
            } else if (claim.kind() == MeetingNotesEvaluation.Kind.KNOWLEDGE_QA) {
                var config = tasks.getKnowledgeQaGrading(submission.taskId(), evidence.taskVersionId());
                if (config == null || !config.enabled() || claim.caseIndex() >= config.cases().size()) {
                    evaluations.finish(claim, Status.ERROR, "该版本的正式用例不可用");
                    return;
                }
                runCase(claim, config.cases().size(), () -> knowledgeQa.run(graph, config, config.cases().get(claim.caseIndex()),
                        submission.userId(), submission.taskId(), attempt));
            } else {
                var config = tasks.getMeetingNotesGrading(submission.taskId(), evidence.taskVersionId());
                if (config == null || !config.enabled() || config.cases() == null || claim.caseIndex() >= config.cases().size()) {
                    evaluations.finish(claim, Status.ERROR, "该版本的正式用例不可用");
                    return;
                }
                runCase(claim, config.cases().size(), () -> runner.run(graph, config.cases().get(claim.caseIndex()),
                        submission.userId(), submission.taskId()));
            }
        } catch (MeetingNotesEvaluationRunner.CapacityUnavailable busy) {
            metrics.counter("lab.evaluation.capacity.refused").increment();
            // 容量拒绝明确发生在启动前，可以推迟同一用例。其余未知终态标记评测异常。
            evaluations.delay(claim);
        }
    }

    private void runCase(MeetingNotesEvaluationStore.Claim claim, int total, Supplier<MeetingNotesEvaluation.Case> execute) {
        if (!evaluations.startCase(claim, total)) return;
        long start = System.nanoTime();
        try {
            var result = execute.get();
            evaluations.finishCase(claim, result, total);
        } finally {
            metrics.timer("lab.evaluation.case.duration", "kind", claim.kind().name())
                    .record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
        }
    }
}
