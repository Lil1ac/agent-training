package com.dify.infra.app.chat.feedback.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;

/**
 * 获取应用反馈列表响应。对应 API：GET /app/feedbacks。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppFeedbacksResponse {

    private List<FeedbackItem> data;
}
