package com.dify.infra.app.knowledge.segment.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 子块列表响应（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChildChunkListResponse {

    @JsonProperty("data")
    private List<ChildChunk> data;

    @JsonProperty("total")
    private Integer total;

    @JsonProperty("total_pages")
    private Integer totalPages;

    @JsonProperty("page")
    private Integer page;

    @JsonProperty("limit")
    private Integer limit;
}
