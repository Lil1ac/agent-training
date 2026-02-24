package com.dify.infra.app.knowledge.segment.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 段落列表响应（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class SegmentListResponse {

    @JsonProperty("data")
    private List<Segment> data;

    @JsonProperty("doc_form")
    private String docForm;

    @JsonProperty("has_more")
    private Boolean hasMore;

    @JsonProperty("limit")
    private Integer limit;

    @JsonProperty("total")
    private Integer total;

    @JsonProperty("page")
    private Integer page;
}
