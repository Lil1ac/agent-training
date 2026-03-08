package com.dify.infra.app.workflow.run.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

/**
 * Workflow SSE 流式事件（data: {...} 的 JSON 对象）。
 * event 类型不固定，因此 data 使用 JsonNode 承载，避免因结构差异导致反序列化失败。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkflowStreamEvent {

    private String event;

    @JsonProperty("workflow_run_id")
    private String workflowRunId;

    @JsonProperty("task_id")
    private String taskId;

    @JsonProperty("message_id")
    private String messageId;

    @JsonProperty("conversation_id")
    private String conversationId;

    private JsonNode data;
}
