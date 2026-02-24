package com.dify.infra.app.knowledge.segment.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 文档块（段落）实体（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class Segment {

    @JsonProperty("id")
    private String id;

    @JsonProperty("position")
    private Integer position;

    @JsonProperty("document_id")
    private String documentId;

    @JsonProperty("content")
    private String content;

    @JsonProperty("answer")
    private String answer;

    @JsonProperty("word_count")
    private Integer wordCount;

    @JsonProperty("tokens")
    private Integer tokens;

    @JsonProperty("keywords")
    private List<String> keywords;

    @JsonProperty("index_node_id")
    private String indexNodeId;

    @JsonProperty("index_node_hash")
    private String indexNodeHash;

    @JsonProperty("hit_count")
    private Integer hitCount;

    @JsonProperty("enabled")
    private Boolean enabled;

    @JsonProperty("disabled_at")
    private Long disabledAt;

    @JsonProperty("disabled_by")
    private String disabledBy;

    @JsonProperty("status")
    private String status;

    @JsonProperty("created_by")
    private String createdBy;

    @JsonProperty("created_at")
    private Long createdAt;

    @JsonProperty("indexing_at")
    private Long indexingAt;

    @JsonProperty("completed_at")
    private Long completedAt;

    @JsonProperty("error")
    private String error;

    @JsonProperty("stopped_at")
    private Long stoppedAt;

    @JsonProperty("summary")
    private String summary;
}
