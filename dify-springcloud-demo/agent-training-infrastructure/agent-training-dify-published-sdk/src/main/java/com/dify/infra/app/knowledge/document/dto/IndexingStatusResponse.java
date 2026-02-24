package com.dify.infra.app.knowledge.document.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 文档索引进度响应（知识库 API）。
 * <p>
 * 对应 API：GET /v1/datasets/{dataset_id}/documents/{batch}/indexing-status。
 * </p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class IndexingStatusResponse {

    @JsonProperty("data")
    private List<IndexingStatus> data;
}
