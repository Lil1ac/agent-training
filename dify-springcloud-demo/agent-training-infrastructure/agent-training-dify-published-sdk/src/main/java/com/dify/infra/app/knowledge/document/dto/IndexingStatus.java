package com.dify.infra.app.knowledge.document.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 单条文档索引进度（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class IndexingStatus {

    @JsonProperty("id")
    private String id;

    @JsonProperty("indexing_status")
    private String indexingStatus;

    @JsonProperty("processing_started_at")
    private Double processingStartedAt;

    @JsonProperty("parsing_completed_at")
    private Double parsingCompletedAt;

    @JsonProperty("cleaning_completed_at")
    private Double cleaningCompletedAt;

    @JsonProperty("splitting_completed_at")
    private Double splittingCompletedAt;

    @JsonProperty("completed_at")
    private Double completedAt;

    @JsonProperty("paused_at")
    private Double pausedAt;

    @JsonProperty("error")
    private String error;

    @JsonProperty("stopped_at")
    private Double stoppedAt;

    @JsonProperty("completed_segments")
    private Integer completedSegments;

    @JsonProperty("total_segments")
    private Integer totalSegments;
}
