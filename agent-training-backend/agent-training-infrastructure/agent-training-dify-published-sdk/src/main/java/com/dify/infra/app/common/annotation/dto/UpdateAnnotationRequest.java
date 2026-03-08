package com.dify.infra.app.common.annotation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 更新标注请求体。对应 API：PUT /apps/annotations/{annotation_id}。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class UpdateAnnotationRequest {

    private String question;
    private String answer;
}
