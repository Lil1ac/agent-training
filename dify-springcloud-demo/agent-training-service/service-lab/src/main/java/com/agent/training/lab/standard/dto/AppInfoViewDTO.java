package com.agent.training.lab.standard.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 应用信息展示：合并 Dify GET /v1/info 与 GET /v1/site 的返回，供前端展示 name、description、custom_disclaimer 等。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AppInfoViewDTO {
    /** GET /v1/info：name、description、tags、mode、author_name 等 */
    private Map<String, Object> info;
    /** GET /v1/site：title、icon、description、copyright、custom_disclaimer、default_language 等 */
    private Map<String, Object> site;
}
