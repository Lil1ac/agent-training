package com.dify.infra.app.chat.message.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 聊天响应元数据。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ResponseMetadata {

    private ChatUsage usage;
}
