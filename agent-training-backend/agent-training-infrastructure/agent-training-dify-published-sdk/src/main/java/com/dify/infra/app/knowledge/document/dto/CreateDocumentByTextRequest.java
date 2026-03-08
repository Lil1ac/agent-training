package com.dify.infra.app.knowledge.document.dto;

import com.dify.infra.app.knowledge.dataset.dto.RetrievalModel;
import com.dify.infra.app.knowledge.dataset.dto.SummaryIndexSetting;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 从文本创建文档请求（知识库 API）。
 * <p>
 * 对应 API：POST /v1/datasets/{dataset_id}/document/create-by-text。
 * </p>
 */
@Data
public class CreateDocumentByTextRequest {

    @JsonProperty("name")
    private String name;

    @JsonProperty("text")
    private String text;

    @JsonProperty("indexing_technique")
    private String indexingTechnique; // high_quality, economy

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
