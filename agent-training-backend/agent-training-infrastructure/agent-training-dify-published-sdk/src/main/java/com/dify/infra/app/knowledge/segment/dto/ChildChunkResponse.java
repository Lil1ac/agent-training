package com.dify.infra.app.knowledge.segment.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 单条子块响应（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChildChunkResponse {

    @JsonProperty("data")
    private ChildChunk data;
}
