package com.dify.infra.app.common.annotation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 标注回复初始设置请求体。对应 API：POST /apps/annotation-reply/{action}。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class InitialAnnotationReplySettingsRequest {

    @JsonProperty("score_threshold")
    private Double scoreThreshold;

    @JsonProperty("embedding_provider_name")
    private String embeddingProviderName;

    @JsonProperty("embedding_model_name")
    private String embeddingModelName;
}
