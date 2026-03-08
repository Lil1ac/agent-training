package com.dify.infra.app.knowledge.document.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 文档创建响应（知识库 API）。
 * <p>
 * 对应 create-by-text / create-by-file 的 200 响应。
 * </p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DocumentCreationResponse {

    @JsonProperty("document")
    private Document document;

    @JsonProperty("batch")
    private String batch;
}
