package com.dify.infra.app.knowledge.segment.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 子块实体（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChildChunk {

    @JsonProperty("id")
    private String id;

    @JsonProperty("segment_id")
    private String segmentId;

    @JsonProperty("content")
    private String content;

    @JsonProperty("word_count")
    private Integer wordCount;

    @JsonProperty("tokens")
    private Integer tokens;

    @JsonProperty("index_node_id")
    private String indexNodeId;

    @JsonProperty("index_node_hash")
    private String indexNodeHash;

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
}
