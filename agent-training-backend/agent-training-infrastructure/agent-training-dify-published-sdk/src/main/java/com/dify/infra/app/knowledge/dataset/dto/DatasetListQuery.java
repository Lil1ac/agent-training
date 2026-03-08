package com.dify.infra.app.knowledge.dataset.dto;

import lombok.Data;

import java.util.List;

/**
 * 知识库列表查询参数（知识库 API）。
 * <p>
 * 对应 API：GET /v1/datasets。用于分页与过滤。
 * </p>
 */
@Data
public class DatasetListQuery {

    /** 按名称过滤的搜索关键词。 */
    private String keyword;

    /** 要过滤的标签 ID 列表，数据集须具有所有指定标签。 */
    private List<String> tagIds;

    /** 分页页码，默认 1。 */
    private Integer page;

    /** 每页条数，默认 20，最大 100。 */
    private Integer limit;

    /** 是否包含所有数据集（仅工作区所有者有效）。 */
    private Boolean includeAll;
}
