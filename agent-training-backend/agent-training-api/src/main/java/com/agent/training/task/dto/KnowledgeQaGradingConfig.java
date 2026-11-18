package com.agent.training.task.dto;

import java.util.List;
import java.util.UUID;

/** 教师专用题库配置。后三项模型信息与资料版本由平台锁定，学生任务响应不包含本类型。 */
public record KnowledgeQaGradingConfig(boolean enabled, UUID datasetId, UUID judgeModelId, List<Case> cases,
                                       String datasetRevision, String judgeProvider, String judgeModel,
                                       Long judgeModelRevision) {
    public static KnowledgeQaGradingConfig disabled() {
        return new KnowledgeQaGradingConfig(false, null, null, List.of(), null, null, null, null);
    }

    public record Case(String name, String question, String expectedFacts, String referenceText, String citation) {}
}
