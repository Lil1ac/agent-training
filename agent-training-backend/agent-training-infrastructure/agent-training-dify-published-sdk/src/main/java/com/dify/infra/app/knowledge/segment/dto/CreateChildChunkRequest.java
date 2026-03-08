package com.dify.infra.app.knowledge.segment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 创建子块请求（知识库 API）。
 */
@Data
public class CreateChildChunkRequest {

    @JsonProperty("content")
    private String content;
}
