package com.dify.infra.app.knowledge.segment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 创建段落时单条段落输入（知识库 API）。
 */
@Data
public class SegmentItemInput {

    @JsonProperty("content")
    private String content;

    @JsonProperty("answer")
    private String answer;

    @JsonProperty("keywords")
    private List<String> keywords;
}
