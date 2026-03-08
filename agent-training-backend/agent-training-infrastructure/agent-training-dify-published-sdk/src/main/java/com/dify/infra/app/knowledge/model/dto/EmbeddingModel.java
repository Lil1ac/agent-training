package com.dify.infra.app.knowledge.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 嵌入模型项（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class EmbeddingModel {

    @JsonProperty("model")
    private String model;

    @JsonProperty("label")
    private Map<String, String> label;

    @JsonProperty("model_type")
    private String modelType;

    @JsonProperty("features")
    private List<Object> features;

    @JsonProperty("fetch_from")
    private String fetchFrom;

    @JsonProperty("model_properties")
    private Map<String, Object> modelProperties;

    @JsonProperty("deprecated")
    private Boolean deprecated;

    @JsonProperty("status")
    private String status;

    @JsonProperty("load_balancing_enabled")
    private Boolean loadBalancingEnabled;
}
