package com.dify.infra.app.core;

/**
 * Dify service-api baseUrl 规范化工具。
 * 兼容两种配置：
 * 1) http(s)://host
 * 2) http(s)://host/v1
 *
 * 最终输出：不以 / 结尾，且一定包含 /v1。
 */
public final class DifyAppBaseUrl {

    private DifyAppBaseUrl() {
    }

    public static String normalizeToV1BaseUrl(String configuredBaseUrl) {
        if (configuredBaseUrl == null || configuredBaseUrl.isBlank()) {
            throw new IllegalArgumentException("dify app baseUrl 不能为空");
        }

        String baseUrl = configuredBaseUrl.trim();

        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }

        if (baseUrl.endsWith("/v1")) {
            return baseUrl;
        }
        return baseUrl + "/v1";
    }
}

