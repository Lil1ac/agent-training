package com.dify.infra.app.workflow.appinfo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 获取应用基本信息返回体（GET /info）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppInfoResponse {

    private String name;

    private String description;

    private List<String> tags;

    private String mode;

    @JsonProperty("author_name")
    private String authorName;
}
