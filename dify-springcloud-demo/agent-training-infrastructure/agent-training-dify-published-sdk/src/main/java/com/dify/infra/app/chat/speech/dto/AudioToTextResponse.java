package com.dify.infra.app.chat.speech.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 语音转文字响应。对应 API：POST /audio-to-text。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AudioToTextResponse {

    private String text;
}
