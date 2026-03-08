package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 知识库检索响应（知识库 API）。
 * <p>
 * 对应 API：POST /v1/datasets/{dataset_id}/retrieve。
 * </p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class RetrieveResponse {

    @JsonProperty("query")
    private RetrieveQuery query;

    @JsonProperty("records")
    private List<RetrievedRecord> records;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RetrieveQuery {
        @JsonProperty("content")
        private String content;
    }
}
