package com.dify.infra.app.workflow.run.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 获取 Workflow 日志返回体（分页）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkflowLogsResponse {

    private Integer page;

    private Integer limit;

    private Integer total;

    @JsonProperty("has_more")
    private Boolean hasMore;

    private List<WorkflowLogItem> data;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WorkflowLogItem {

        private String id;

        @JsonProperty("workflow_run")
        private WorkflowRunLog workflowRun;

        @JsonProperty("created_from")
        private String createdFrom;

        @JsonProperty("created_by_role")
        private String createdByRole;

        @JsonProperty("created_by_account")
        private String createdByAccount;

        @JsonProperty("created_at")
        private Long createdAt;

        @JsonProperty("created_by_end_user")
        private CreatedByEndUser createdByEndUser;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WorkflowRunLog {

        private String id;

        private String version;

        private String status;

        private String error;

        @JsonProperty("elapsed_time")
        private Double elapsedTime;

        @JsonProperty("total_tokens")
        private Integer totalTokens;

        @JsonProperty("total_steps")
        private Integer totalSteps;

        @JsonProperty("created_at")
        private Long createdAt;

        @JsonProperty("finished_at")
        private Long finishedAt;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CreatedByEndUser {

        private String id;

        private String type;

        @JsonProperty("is_anonymous")
        private Boolean anonymous;

        @JsonProperty("session_id")
        private String sessionId;
    }
}
