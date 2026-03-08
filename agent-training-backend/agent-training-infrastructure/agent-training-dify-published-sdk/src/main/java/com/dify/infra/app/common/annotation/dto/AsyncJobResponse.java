package com.dify.infra.app.common.annotation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 异步任务响应（标注回复设置等）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AsyncJobResponse {

    @JsonProperty("job_id")
    private String jobId;

    @JsonProperty("job_status")
    private String jobStatus;
}
