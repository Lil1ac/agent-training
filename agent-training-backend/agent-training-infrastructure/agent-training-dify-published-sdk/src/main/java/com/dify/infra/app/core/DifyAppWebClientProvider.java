package com.dify.infra.app.core;

import io.netty.channel.ChannelOption;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

import java.time.Duration;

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
        ConnectionProvider provider = ConnectionProvider.builder("dify-app-pool")
                .maxConnections(100)
                .pendingAcquireMaxCount(100)
                .pendingAcquireTimeout(Duration.ofSeconds(30))
                .maxIdleTime(Duration.ofSeconds(300))
                .maxLifeTime(Duration.ofSeconds(600))
                .build();
        HttpClient httpClient = HttpClient.create(provider)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 10000)
                .responseTimeout(Duration.ofSeconds(60));
        this.webClient = WebClient.builder()
                .baseUrl(v1BaseUrl)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }
}

