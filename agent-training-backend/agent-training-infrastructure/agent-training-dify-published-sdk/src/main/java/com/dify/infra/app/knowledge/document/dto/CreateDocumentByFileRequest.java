package com.dify.infra.app.knowledge.document.dto;

import com.dify.infra.app.knowledge.dataset.dto.RetrievalModel;
import com.dify.infra.app.knowledge.dataset.dto.SummaryIndexSetting;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 从文件创建文档时 multipart 中 "data" 部分的请求体（知识库 API）。
 * <p>
 * 对应 API：POST /v1/datasets/{dataset_id}/document/create-by-file，请求体为 multipart：data（本类序列化为 JSON）+ file（二进制）。
 * </p>
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CreateDocumentByFileRequest {

    @JsonProperty("name")
    private String name;

    @JsonProperty("indexing_technique")
    private String indexingTechnique;

    @JsonProperty("doc_form")
    private String docForm; // text_model, hierarchical_model, qa_model

    @JsonProperty("doc_language")
    private String docLanguage;

    @JsonProperty("process_rule")
    private ProcessRule processRule;

    @JsonProperty("retrieval_model")
    private RetrievalModel retrievalModel;

    @JsonProperty("embedding_model")
    private String embeddingModel;

    @JsonProperty("embedding_model_provider")
    private String embeddingModelProvider;

    @JsonProperty("summary_index_setting")
    private SummaryIndexSetting summaryIndexSetting;
}
