package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.task.client.PracticeTrialClient;
import com.agent.training.task.dto.PracticeTrial;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

import static com.agent.training.task.service.PracticeJobs.Stage;

/** 一次领取只推进一步。进程退出最多影响一个在途调用，已完成用例不会在恢复时重放。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PracticeJobRunner {
    private final PracticeJobs jobs;
    private final PracticeAiService ai;
    private final PracticeTrialClient trials;
    private final KnowledgeAccessClient knowledge;
    private static final ObjectMapper JSON = new ObjectMapper();

    boolean runNext() {
        var job = jobs.claim();
        if (job == null) return false;
        try {
            var request = job.request();
            var p = job.data();
            switch (job.stage()) {
                case GENERATING -> {
                    var source = request.datasetId() == null ? null : knowledge.practiceSource(request.datasetId());
                    if (request.datasetId() != null && (source == null || source.revision() == null
                            || source.passages() == null || source.passages().isEmpty())) {
                        throw new BusinessException(409, "共享知识库尚未就绪");
                    }
                    if (!jobs.ready(job)) return true;
                    var proposal = ai.propose(job.owner(), request.modelId(), request.requirement(), request.datasetId(),
                            source == null ? List.of() : source.passages(), job.ordinal(), request.count(),
                            jobs.previous(job), p.correction);
                    jobs.generated(job, proposal, source == null ? null : source.revision());
                }
                case PREPARING -> {
                    if (jobs.ready(job)) jobs.prepare(job);
                }
                case REPAIRING -> {
                    if (jobs.ready(job)) jobs.repaired(job, ai.repair(job.owner(), request.requirement(),
                            p.model, p.spec, p.config, p.answers));
                }
                case TESTING, RETESTING -> {
                    var graph = job.stage() == Stage.TESTING ? p.snapshot.reference() : p.candidate;
                    int index = p.results(job.stage()).size();
                    var receipt = jobs.begin(job, graph, index);
                    if (receipt == null) return true;
                    var result = trials.trial(new PracticeTrial.Request(job.owner(),
                            JSON.convertValue(graph, new TypeReference<>() {}), p.config, index));
                    if (result == null || result.result() == null || !p.config.cases().get(index).name()
                            .equals(result.result().path("name").asText())) {
                        throw new IllegalStateException("试评结果不对应当前用例");
                    }
                    jobs.recorded(job, receipt, result);
                }
            }
        } catch (RuntimeException error) {
            if (job.stage() == Stage.GENERATING && error instanceof PracticeAiService.InvalidPlan invalid
                    && job.request().autoRepair() && job.data().correction == null) {
                jobs.correctFormat(job, invalid);
                return true;
            }
            // 不保存原始模型响应、网关错误正文或私有输入。无法确定远端终态时绝不自动重放。
            log.warn("出题步骤中断，job={} stage={} error={}", job.id(), job.stage(), error.getClass().getSimpleName());
            boolean uncertain = job.stage() == Stage.TESTING || job.stage() == Stage.RETESTING
                    || !(error instanceof BusinessException) || ((BusinessException) error).getCode() == 504;
            String text = switch (job.stage()) {
                case GENERATING -> generationFailure(error);
                case PREPARING -> "未能锁定当前判题资料或评分模型版本，请检查后重新试评";
                case REPAIRING -> "未获得可用的修正方案，保留了初次试评结果和原参考图";
                default -> "本例结果未确认，已保留之前的试评进度";
            };
            jobs.fail(job, uncertain ? "UNKNOWN" : "ERROR", text);
        }
        return true;
    }

    private static String generationFailure(RuntimeException error) {
        if (error instanceof PracticeAiService.InvalidPlan invalid) return invalid.getMessage();
        if (!(error instanceof BusinessException ex)) return "未能确认生成结果，请核对后台服务状态";
        if ("task_ai_unsupported".equals(ex.getErrorCode())) return "需求超出了可评测范围，请调整题型或资料";
        return switch (ex.getCode()) {
            case 429 -> "模型服务忙或额度不足，请稍后继续";
            case 504 -> "未能确认出题模型的响应，请核对服务后继续";
            case 502 -> "模型服务未返回有效内容，请检查模型配置或可用性";
            case 503 -> "出题模型或模板不可用，请检查平台模型目录";
            case 409 -> "判题共享知识库发生变化或尚未就绪";
            default -> "题目未通过草稿校验，请检查出题要求和资料";
        };
    }
}
