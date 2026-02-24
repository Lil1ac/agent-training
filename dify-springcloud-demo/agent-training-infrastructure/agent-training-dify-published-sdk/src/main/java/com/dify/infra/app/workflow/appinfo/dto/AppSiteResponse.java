package com.dify.infra.app.workflow.appinfo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 获取应用 WebApp 设置返回体（GET /site）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppSiteResponse {

    private String title;

    @JsonProperty("icon_type")
    private String iconType;

    private String icon;

    @JsonProperty("icon_background")
    private String iconBackground;

    @JsonProperty("icon_url")
    private String iconUrl;

    private String description;

    private String copyright;

    @JsonProperty("privacy_policy")
    private String privacyPolicy;

    @JsonProperty("custom_disclaimer")
    private String customDisclaimer;

    @JsonProperty("default_language")
    private String defaultLanguage;

    @JsonProperty("show_workflow_steps")
    private Boolean showWorkflowSteps;
}
