package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 知识库列表响应（知识库 API）。
 * <p>
 * 对应 API：GET /v1/datasets。
 * </p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DatasetListResponse {

    @JsonProperty("data")
    private List<Dataset> data;

    @JsonProperty("has_more")
    private Boolean hasMore;

    @JsonProperty("limit")
    private Integer limit;

    @JsonProperty("total")
    private Integer total;

    @JsonProperty("page")
    private Integer page;
}
