package com.dify.infra.app.chat.message.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;

/**
 * 获取下一轮建议问题列表响应。对应 API：GET /messages/{message_id}/suggested。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class SuggestedQuestionsResponse {

    private String result;

    /** 建议问题列表。 */
    private List<String> data;
}
