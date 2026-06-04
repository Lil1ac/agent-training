package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 创建知识库请求（知识库 API）。
 * <p>
 * 对应 API：POST /v1/datasets。
 * </p>
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CreateDatasetRequest {

    @JsonProperty("name")
    private String name;

    @JsonProperty("description")
    private String description;

    @JsonProperty("indexing_technique")
    private String indexingTechnique; // high_quality, economy

    @JsonProperty("permission")
    private String permission; // only_me, all_team_members, partial_members

    @JsonProperty("provider")
    private String provider; // vendor, external

    @JsonProperty("external_knowledge_api_id")
    private String externalKnowledgeApiId;

    @JsonProperty("external_knowledge_id")
    private String externalKnowledgeId;

    @JsonProperty("embedding_model")
    private String embeddingModel;

    @JsonProperty("embedding_model_provider")
    private String embeddingModelProvider;

    @JsonProperty("retrieval_model")
    private RetrievalModel retrievalModel;

    @JsonProperty("summary_index_setting")
    private SummaryIndexSetting summaryIndexSetting;
}
