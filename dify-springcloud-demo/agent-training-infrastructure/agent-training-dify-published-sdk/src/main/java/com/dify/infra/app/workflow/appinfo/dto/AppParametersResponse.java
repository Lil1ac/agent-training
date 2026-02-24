package com.dify.infra.app.workflow.appinfo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

/**
 * 获取应用参数返回体（GET /parameters）。
 * 该结构随应用配置变化较大，因此用 JsonNode 承载。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppParametersResponse {

    @JsonProperty("user_input_form")
    private JsonNode userInputForm;

    @JsonProperty("file_upload")
    private JsonNode fileUpload;

    @JsonProperty("system_parameters")
    private JsonNode systemParameters;
}
