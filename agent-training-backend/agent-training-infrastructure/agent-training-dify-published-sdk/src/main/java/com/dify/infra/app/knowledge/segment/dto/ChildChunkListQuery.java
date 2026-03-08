package com.dify.infra.app.knowledge.segment.dto;

import lombok.Data;

/**
 * 子块列表查询参数（知识库 API）。
 */
@Data
public class ChildChunkListQuery {

    private String keyword;
    private Integer page;
    private Integer limit;
}
