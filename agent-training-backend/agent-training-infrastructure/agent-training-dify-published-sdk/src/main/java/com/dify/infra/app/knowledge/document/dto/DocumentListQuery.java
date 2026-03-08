package com.dify.infra.app.knowledge.document.dto;

import lombok.Data;

/**
 * 文档列表查询参数（知识库 API）。
 * <p>
 * 对应 API：GET /v1/datasets/{dataset_id}/documents。
 * </p>
 */
@Data
public class DocumentListQuery {

    /** 在文档名称中搜索的关键词。 */
    private String keyword;

    /** 分页页码，默认 1。 */
    private Integer page;

    /** 每页条数，默认 20，最大 100。 */
    private Integer limit;
}
