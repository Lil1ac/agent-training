package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 知识库检索请求（知识库 API）。
 * <p>
 * 对应 API：POST /v1/datasets/{dataset_id}/retrieve。
 * </p>
 */
@Data
public class RetrieveRequest {

    @JsonProperty("query")
    private String query;

    @JsonProperty("retrieval_model")
    private RetrievalModel retrievalModel;
}
