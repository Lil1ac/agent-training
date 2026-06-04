package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 检索模型配置（知识库 API）。
 * <p>
 * 用于检索请求与知识库创建/更新中的 retrieval_model。
 * </p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RetrievalModel {

    @JsonProperty("search_method")
    private String searchMethod; // hybrid_search, semantic_search, full_text_search, keyword_search

    @JsonProperty("reranking_enable")
    private Boolean rerankingEnable;

    @JsonProperty("reranking_mode")
    private String rerankingMode; // reranking_model, weighted_score

    @JsonProperty("reranking_model")
    private RerankingModelConfig rerankingModel;

    @JsonProperty("top_k")
    private Integer topK;

    @JsonProperty("score_threshold_enabled")
    private Boolean scoreThresholdEnabled;

    @JsonProperty("score_threshold")
    private Double scoreThreshold;

    @JsonProperty("weights")
    private Object weights;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RerankingModelConfig {
        @JsonProperty("reranking_provider_name")
        private String rerankingProviderName;
        @JsonProperty("reranking_model_name")
        private String rerankingModelName;
    }
}
