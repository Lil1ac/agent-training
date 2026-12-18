package com.agent.training.lab.core.trial;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.runtime.NodeCapabilities.Passage;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 单题检索试验。请求不接受用户身份、节点产物、凭据或正式交卷 ID。 */
public final class KnowledgeTrial {
    private KnowledgeTrial() {}

    /** 仅由自由实验路由建立，需要同时核验发布版本和本人保存的实验进度。 */
    public record Experiment(UUID taskId, UUID versionId) {
        public Experiment {
            if (taskId == null || versionId == null) throw new BusinessException(400, "缺少实验任务版本");
        }
    }

    public record Request(UUID requestId, UUID baseRunId, UUID datasetId, UUID modelId, String question,
                          int textTopK, int vectorTopK, int vectorWeight, int keep, String instruction) {
        void validate() {
            if (requestId == null || requestId.equals(baseRunId) || datasetId == null || modelId == null
                    || question == null || question.isBlank() || question.length() > 500
                    || instruction == null || instruction.isBlank() || instruction.length() > 2000
                    || textTopK < 0 || textTopK > 10 || vectorTopK < 0 || vectorTopK > 10
                    || textTopK + vectorTopK == 0 || keep < 1 || keep > 6 || vectorWeight < 1 || vectorWeight > 99) {
                throw new BusinessException(400, "请选择知识库和模型，填写问题与提示词，并至少启用一路检索");
            }
        }
    }

    public record Ranked(Passage passage, Integer textRank, Integer vectorRank) {}

    public record Result(UUID runId, UUID baseRunId, Map<String, WorkflowDag.Trace> steps,
                         List<Ranked> evidence, String answer) {}

    record Execution(Result result, WorkflowDag.Checkpoint checkpoint) {}
}
