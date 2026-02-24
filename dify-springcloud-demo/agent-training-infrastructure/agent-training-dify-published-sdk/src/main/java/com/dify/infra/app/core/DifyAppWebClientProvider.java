package com.dify.infra.app.core;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * 统一管理 Dify service-api 的 WebClient（发布态应用 API）。
 * 说明：鉴权是每次调用时传入 appApiKey，因此这里不做全局 Authorization 注入。
 */
@Component
public class DifyAppWebClientProvider {

    @Value("${dify.app.base-url:${dify.api.base-url}}")
    private String configuredBaseUrl;

    @Getter
    private WebClient webClient;

    @PostConstruct
    public void init() {
        String v1BaseUrl = DifyAppBaseUrl.normalizeToV1BaseUrl(configuredBaseUrl);
        this.webClient = WebClient.builder()
                .baseUrl(v1BaseUrl)
                .build();
    }
}

