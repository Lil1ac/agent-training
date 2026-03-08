package com.dify.infra.app.knowledge.segment.dto;

import lombok.Data;

/**
 * 段落列表查询参数（知识库 API）。
 * <p>
 * 对应 API：GET /v1/datasets/{dataset_id}/documents/{document_id}/segments。
 * </p>
 */
@Data
public class SegmentListQuery {

    private String keyword;
    private String status;
    private Integer page;
    private Integer limit;
}
