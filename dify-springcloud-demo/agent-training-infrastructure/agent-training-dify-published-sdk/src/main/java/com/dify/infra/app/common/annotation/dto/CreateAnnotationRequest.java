package com.dify.infra.app.common.annotation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 创建标注请求体。对应 API：POST /apps/annotations。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class CreateAnnotationRequest {

    private String question;
    private String answer;
}
