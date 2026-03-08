package com.dify.infra.app.chat.message.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 发送对话消息请求体。对应 API：POST /chat-messages。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChatRequest {

    /** 用户输入/提问内容（必填）。 */
    private String query;

    /** 用户标识，应用内唯一（必填）。 */
    private String user;

    /** App 定义的变量值，可为文件则填 ChatInputFile。 */
    private Map<String, Object> inputs;

    @JsonProperty("response_mode")
    private String responseMode;

    @JsonProperty("conversation_id")
    private String conversationId;

    /** 文件列表，仅当模型支持 Vision 时可用。 */
    private List<ChatInputFile> files;

    @JsonProperty("auto_generate_name")
    private Boolean autoGenerateName;
}
