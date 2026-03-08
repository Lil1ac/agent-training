package com.dify.infra.app.chat.message.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 操作成功响应（如停止生成）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class SuccessResultResponse {

    private String result;
}
