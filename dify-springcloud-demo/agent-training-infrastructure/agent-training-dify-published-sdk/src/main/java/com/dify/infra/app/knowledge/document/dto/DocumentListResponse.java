package com.dify.infra.app.knowledge.document.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 文档列表响应（知识库 API）。
 * <p>
 * 对应 API：GET /v1/datasets/{dataset_id}/documents。
 * </p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DocumentListResponse {

    @JsonProperty("data")
    private List<Document> data;

    @JsonProperty("has_more")
    private Boolean hasMore;

    @JsonProperty("limit")
    private Integer limit;

    @JsonProperty("total")
    private Integer total;

    @JsonProperty("page")
    private Integer page;
}
