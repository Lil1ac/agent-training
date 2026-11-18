package com.agent.training.dify.dto;

import lombok.Data;
import java.util.UUID;

/** 平台持有的知识库设置；模型只保存目录引用，凭据仍由模型配置模块管理。 */
@Data
public class KnowledgeDatasetSettings {
    private String indexingTechnique = "high_quality";
    private UUID embeddingModelId;
    private String searchMethod = "semantic_search";
    private Integer topK = 4;
    private Boolean scoreThresholdEnabled = false;
    private Double scoreThreshold = 0.5;
    private Boolean rerankingEnable = false;
    private UUID rerankingModelId;
    private StudentDocumentUploadOptions processing = new StudentDocumentUploadOptions();
}
