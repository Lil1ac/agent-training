package com.agent.training.resource.dto;

import lombok.Data;
import java.util.UUID;

/** 平台持有的知识库设置；模型只保存目录引用，凭据仍由模型配置模块管理。 */
@Data
public class KnowledgeDatasetSettings {
    private String indexingTechnique = "high_quality";
    private UUID embeddingModelId;
}
