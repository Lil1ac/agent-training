package com.dify.infra.app.common.annotation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 单个标注条目。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AnnotationItem {

    private String id;

    private String question;

    private String answer;

    @JsonProperty("hit_count")
    private Integer hitCount;

    @JsonProperty("created_at")
    private Long createdAt;
}
