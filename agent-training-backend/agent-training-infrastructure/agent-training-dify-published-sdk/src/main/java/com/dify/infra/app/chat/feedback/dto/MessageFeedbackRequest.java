package com.dify.infra.app.chat.feedback.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 消息反馈请求体。对应 API：POST /messages/{message_id}/feedbacks。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MessageFeedbackRequest {

    /** 用户标识（必填）。 */
    private String user;

    /** 点赞 like / 点踩 dislike / 撤销 null。 */
    private String rating;

    /** 反馈具体信息。 */
    private String content;
}
