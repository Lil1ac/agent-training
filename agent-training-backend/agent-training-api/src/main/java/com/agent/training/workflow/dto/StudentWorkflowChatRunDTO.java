package com.agent.training.workflow.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 聊天工作流（多轮对话）执行请求 DTO。
 * 与 StudentWorkflowRunDTO 分离，仅用于 POST /api/student-workflow/execute/chat/stream。
 */
@Data
public class StudentWorkflowChatRunDTO {

    private UUID userId;
    private UUID taskId;
    private UUID workflowId;

    /** 工作流图（与单次执行一致的结构） */
    private Map<String, Object> graph;

    /** 用户当轮输入，以请求顶层 query 传给 Dify，对应工作流内 {#sys.query#}（不放入 inputs） */
    private String query;

    @JsonProperty("conversation_id")
    private String conversationId;

    @JsonProperty("parent_message_id")
    private String parentMessageId;

    /** 可选输入参数 */
    private Object inputs;

    /** 可选文件列表，以请求顶层 files 传给 Dify，对应工作流内 sys.files（不放入 inputs） */
    private List<Object> files;
}
