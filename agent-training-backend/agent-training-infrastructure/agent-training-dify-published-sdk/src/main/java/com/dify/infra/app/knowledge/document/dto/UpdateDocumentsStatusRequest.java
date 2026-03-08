package com.dify.infra.app.knowledge.document.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 批量更新文档状态请求（知识库 API）。
 * <p>
 * 对应 API：PATCH /v1/datasets/{dataset_id}/documents/status/{action}，action=enable/disable/archive/un_archive。
 * </p>
 */
@Data
public class UpdateDocumentsStatusRequest {

    @JsonProperty("document_ids")
    private List<String> documentIds;
}
