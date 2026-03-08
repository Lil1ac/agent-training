package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 摘要自动生成配置（知识库 API）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class SummaryIndexSetting {

    @JsonProperty("enable")
    private Boolean enable;

    @JsonProperty("model_name")
    private String modelName;

    @JsonProperty("model_provider_name")
    private String modelProviderName;

    @JsonProperty("summary_prompt")
    private String summaryPrompt;
}
