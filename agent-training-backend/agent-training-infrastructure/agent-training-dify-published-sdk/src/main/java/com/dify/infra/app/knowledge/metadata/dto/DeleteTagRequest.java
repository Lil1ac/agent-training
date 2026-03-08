package com.dify.infra.app.knowledge.metadata.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 删除知识库类型标签请求（知识库 API）。
 */
@Data
public class DeleteTagRequest {

    @JsonProperty("tag_id")
    private String tagId;
}
