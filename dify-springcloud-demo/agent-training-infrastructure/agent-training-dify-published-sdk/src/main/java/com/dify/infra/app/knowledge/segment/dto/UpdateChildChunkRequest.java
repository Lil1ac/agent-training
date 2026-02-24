package com.dify.infra.app.knowledge.segment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 更新子块请求（知识库 API）。
 */
@Data
public class UpdateChildChunkRequest {

    @JsonProperty("content")
    private String content;
}
