package com.dify.infra.app.knowledge.document.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 文档实体（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class Document {

    @JsonProperty("id")
    private String id;

    @JsonProperty("position")
    private Integer position;

    @JsonProperty("data_source_type")
    private String dataSourceType;

    @JsonProperty("data_source_info")
    private Object dataSourceInfo;

    @JsonProperty("dataset_process_rule_id")
    private String datasetProcessRuleId;

    @JsonProperty("name")
    private String name;

    @JsonProperty("created_from")
    private String createdFrom;

    @JsonProperty("created_by")
    private String createdBy;

    @JsonProperty("created_at")
    private Long createdAt;

    @JsonProperty("tokens")
    private Integer tokens;

    @JsonProperty("indexing_status")
    private String indexingStatus;

    @JsonProperty("error")
    private String error;

    @JsonProperty("enabled")
    private Boolean enabled;

    @JsonProperty("disabled_at")
    private Long disabledAt;

    @JsonProperty("disabled_by")
    private String disabledBy;

    @JsonProperty("archived")
    private Boolean archived;

    @JsonProperty("display_status")
    private String displayStatus;

    @JsonProperty("word_count")
    private Integer wordCount;

    @JsonProperty("hit_count")
    private Integer hitCount;

    @JsonProperty("doc_form")
    private String docForm;
}
