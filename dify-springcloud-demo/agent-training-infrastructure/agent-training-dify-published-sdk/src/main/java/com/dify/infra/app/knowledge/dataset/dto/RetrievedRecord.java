package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 检索结果单条记录（知识库 API）。
 * <p>
 * 对应 POST /v1/datasets/{dataset_id}/retrieve 响应中 records 的每项。
 * </p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class RetrievedRecord {

    @JsonProperty("segment")
    private RetrievedSegmentItem segment;

    @JsonProperty("score")
    private Double score;
}
