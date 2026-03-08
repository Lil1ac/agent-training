package com.dify.infra.app.knowledge.metadata.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 知识库类型标签（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DatasetTag {

    @JsonProperty("id")
    private String id;

    @JsonProperty("name")
    private String name;

    @JsonProperty("type")
    private String type;

    @JsonProperty("binding_count")
    private Integer bindingCount;
}
