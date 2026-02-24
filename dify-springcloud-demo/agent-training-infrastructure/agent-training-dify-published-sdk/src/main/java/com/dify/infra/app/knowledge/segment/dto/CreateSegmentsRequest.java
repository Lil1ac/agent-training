package com.dify.infra.app.knowledge.segment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 向文档添加块请求（知识库 API）。
 * <p>
 * 对应 API：POST /v1/datasets/{dataset_id}/documents/{document_id}/segments。
 * </p>
 */
@Data
public class CreateSegmentsRequest {

    @JsonProperty("segments")
    private List<SegmentItemInput> segments;
}
