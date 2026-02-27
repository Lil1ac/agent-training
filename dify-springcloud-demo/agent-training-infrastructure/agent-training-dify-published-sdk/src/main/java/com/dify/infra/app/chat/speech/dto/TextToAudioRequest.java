package com.dify.infra.app.chat.speech.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 文字转语音请求体。对应 API：POST /text-to-audio。需 user；提供 message_id 或 text 其一。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class TextToAudioRequest {

    private String user;

    @JsonProperty("message_id")
    private String messageId;

    private String text;
}
