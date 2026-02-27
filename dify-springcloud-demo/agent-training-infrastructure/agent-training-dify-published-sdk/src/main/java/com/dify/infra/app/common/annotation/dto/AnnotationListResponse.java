package com.dify.infra.app.common.annotation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 标注列表响应。对应 API：GET /apps/annotations。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AnnotationListResponse {

    private List<AnnotationItem> data;

    @JsonProperty("has_more")
    private Boolean hasMore;

    private Integer limit;

    private Integer total;

    private Integer page;
}
