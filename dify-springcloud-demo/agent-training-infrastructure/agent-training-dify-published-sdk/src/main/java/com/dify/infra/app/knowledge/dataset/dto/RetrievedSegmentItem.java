package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 检索返回的单个段落信息（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class RetrievedSegmentItem {

    @JsonProperty("id")
    private String id;

    @JsonProperty("document_id")
    private String documentId;

    @JsonProperty("content")
    private String content;

    @JsonProperty("answer")
    private String answer;

    @JsonProperty("document")
    private RetrievedSegmentDocument document;
}
