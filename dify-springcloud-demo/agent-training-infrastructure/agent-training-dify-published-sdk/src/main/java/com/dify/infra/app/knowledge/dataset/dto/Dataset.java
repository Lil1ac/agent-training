package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 知识库（数据集）实体（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class Dataset {

    @JsonProperty("id")
    private String id;

    @JsonProperty("name")
    private String name;

    @JsonProperty("description")
    private String description;

    @JsonProperty("provider")
    private String provider;

    @JsonProperty("permission")
    private String permission;

    @JsonProperty("data_source_type")
    private String dataSourceType;

    @JsonProperty("indexing_technique")
    private String indexingTechnique;

    @JsonProperty("app_count")
    private Integer appCount;

    @JsonProperty("document_count")
    private Integer documentCount;

    @JsonProperty("word_count")
    private Integer wordCount;

    @JsonProperty("created_by")
    private String createdBy;

    @JsonProperty("created_at")
    private Long createdAt;

    @JsonProperty("updated_by")
    private String updatedBy;

    @JsonProperty("updated_at")
    private Long updatedAt;

    @JsonProperty("embedding_model")
    private String embeddingModel;

    @JsonProperty("embedding_model_provider")
    private String embeddingModelProvider;

    @JsonProperty("embedding_available")
    private Boolean embeddingAvailable;

    @JsonProperty("summary_index_setting")
    private SummaryIndexSetting summaryIndexSetting;
}
