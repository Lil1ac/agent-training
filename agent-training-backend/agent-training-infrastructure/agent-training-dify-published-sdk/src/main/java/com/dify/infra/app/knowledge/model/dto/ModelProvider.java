package com.dify.infra.app.knowledge.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 模型提供商（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ModelProvider {

    @JsonProperty("provider")
    private String provider;

    @JsonProperty("label")
    private Map<String, String> label;

    @JsonProperty("icon_small")
    private Map<String, String> iconSmall;

    @JsonProperty("icon_large")
    private Map<String, String> iconLarge;

    @JsonProperty("status")
    private String status;

    @JsonProperty("models")
    private List<EmbeddingModel> models;
}
