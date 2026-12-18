package com.agent.training.lab.core.trial;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.client.TaskClient;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.CustomizableThreadFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static com.agent.training.lab.core.trial.KnowledgeTrial.*;

@Service
@RequiredArgsConstructor
public class KnowledgeTrialService {
    private final KnowledgeTrialStore store;
    private final KnowledgeTrialPlan plan;
    private final WorkflowResourceAuthorization authorization;
    private final KnowledgeAccessClient knowledge;
    private final PlatformModelClient models;
    private final TaskClient tasks;
    // 单独限制调试负载，不能挤占正式评测的本地工作线程。运行端仍会校验全局槽位。
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4), new CustomizableThreadFactory("knowledge-trial-"));

    private record Prepared(Resources resources, String scope, String hash) {}

    private Prepared prepare(UUID actor, Experiment experiment, Request request) {
        request.validate();
        var resources = resolve(actor, experiment, request);
        var scope = KnowledgeTrialPlan.scope(actor, request, resources.revision());
        var model = resources.model();
        String hash = WorkflowDag.fingerprint(scope, String.valueOf(request.baseRunId()), model.id().toString(),
                model.provider(), model.model(), model.revision().toString(), String.valueOf(request.textTopK()),
                String.valueOf(request.vectorTopK()), String.valueOf(request.vectorWeight()),
                String.valueOf(request.keep()), request.instruction());
        return new Prepared(resources, scope, hash);
    }

    /** 断连后只查已保存结果。即使首次请求没有抵达服务端，也不能在查询中创建运行。 */
    public Result lookup(UUID actor, Request request) {
        return lookup(actor, null, request);
    }

    public Result lookup(UUID actor, Experiment experiment, Request request) {
        var prepared = prepare(actor, experiment, request);
        return store.find(actor, request.requestId(), prepared.hash()).orElseThrow(() ->
                new BusinessException(404, "暂未查到本次试验，请稍后再查")).result();
    }

    public Result run(UUID actor, Request request) {
        return run(actor, null, request);
    }

    public Result run(UUID actor, Experiment experiment, Request request) {
        return execute(actor, experiment, request, false);
    }

    public Result resume(UUID actor, Experiment experiment, Request request) {
        return execute(actor, experiment, request, true);
    }

    private Result execute(UUID actor, Experiment experiment, Request request, boolean resume) {
        var prepared = prepare(actor, experiment, request);
        var resources = prepared.resources();
        if (!resume) {
            var existing = store.find(actor, request.requestId(), prepared.hash());
            if (existing.isPresent()) return existing.get().result();
        }
        var previous = base(actor, request.baseRunId(), prepared.scope());
        var claim = resume ? store.resume(actor, request.requestId(), prepared.hash())
                : store.reserve(actor, request.requestId(), prepared.hash());
        try {
            // 节点调度器只向外暴露节点状态，鉴权失败还必须禁止保存和展示整次试验。
            var denied = new AtomicReference<RuntimeException>();
            var execution = plan.execute(actor, request, resources.model(), resources.revision(), previous, workers, () -> {
                try {
                    verify(actor, experiment, request, resources);
                } catch (RuntimeException invalid) {
                    denied.set(invalid);
                    throw invalid;
                }
            }, store.journal(claim));
            if (denied.get() != null) throw denied.get();
            verify(actor, experiment, request, resources);
            store.complete(claim, execution);
            return execution.result();
        } catch (RuntimeException failure) {
            store.abandon(claim);
            throw failure;
        }
    }

    private WorkflowDag.Checkpoint base(UUID actor, UUID baseRunId, String scope) {
        if (baseRunId == null) return null;
        var checkpoint = store.find(actor, baseRunId, null).orElseThrow(() ->
                new BusinessException(404, "原试验不可用，请重新开始")).checkpoint();
        if (!scope.equals(checkpoint.scope())) {
            throw new BusinessException(409, "题目或知识库版本已变化，请重新开始");
        }
        return checkpoint;
    }

    private record Resources(String revision, PlatformModelBinding model) {}

    private Resources resolve(UUID actor, Experiment experiment, Request request) {
        if (experiment != null) {
            if (!store.savedRetrieval(actor, experiment, request.datasetId())) {
                throw new BusinessException(403, "请先在当前自由实验中保存所选知识库的检索节点");
            }
            var task = tasks.getTaskById(experiment.taskId());
            if (task == null || !experiment.taskId().equals(task.getId()) || !"PUBLISHED".equals(task.getPublishStatus())
                    || !experiment.versionId().equals(task.getPublishedVersionId())) {
                throw new BusinessException(409, "实验任务已更新或下架，请刷新后再试");
            }
        }
        authorization.authorizeDataset(actor, request.datasetId());
        String revision = knowledge.getGradingCorpusRevision(request.datasetId());
        var model = models.resolveLlm(request.modelId());
        if (revision == null || revision.isBlank() || model == null || !request.modelId().equals(model.id())
                || !"llm".equals(model.type()) || model.revision() == null
                || model.provider() == null || model.provider().isBlank() || model.model() == null || model.model().isBlank()) {
            throw new BusinessException(409, "知识库或模型版本不可用，请检查配置");
        }
        // 身份相同也不能跨教师草稿、任务或版本复用试验产物。
        String scopeRevision = experiment == null ? WorkflowDag.fingerprint("author", revision)
                : WorkflowDag.fingerprint("experiment", experiment.taskId().toString(), experiment.versionId().toString(), revision);
        return new Resources(scopeRevision, model);
    }

    private void verify(UUID actor, Experiment experiment, Request request, Resources expected) {
        if (!expected.equals(resolve(actor, experiment, request))) {
            throw new BusinessException(409, "知识库或模型已更新，请重新开始");
        }
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    void expire() {
        store.expire();
    }

    @PreDestroy
    void stop() {
        workers.shutdownNow();
    }
}
