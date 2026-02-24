package com.dify.infra.app.knowledge.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 可用嵌入模型列表响应（知识库 API）。
 * <p>
 * 对应 API：GET /v1/workspaces/current/models/model-types/text-embedding。
 * </p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class EmbeddingModelsResponse {

    @JsonProperty("data")
    private List<ModelProvider> data;
}
