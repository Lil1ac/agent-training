package com.dify.infra.app.common.appinfo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.Map;

/**
 * 应用 Meta 信息（工具 icon 等）。对应 API：GET /meta。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppMetaResponse {

    @JsonProperty("tool_icons")
    private Map<String, Object> toolIcons;
}
