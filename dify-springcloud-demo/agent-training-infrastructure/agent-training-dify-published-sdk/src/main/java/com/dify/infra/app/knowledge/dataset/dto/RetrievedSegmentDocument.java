package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 检索结果中段落所属文档简要信息（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class RetrievedSegmentDocument {

    @JsonProperty("id")
    private String id;

    @JsonProperty("data_source_type")
    private String dataSourceType;

    @JsonProperty("name")
    private String name;
}
