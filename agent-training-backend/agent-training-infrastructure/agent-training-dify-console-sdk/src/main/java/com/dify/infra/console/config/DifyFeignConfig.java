package com.dify.infra.console.config;

import feign.Retryer;
import feign.codec.ErrorDecoder;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.core5.util.TimeValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.PropertySource;

// 仅由指定的 Feign 客户端子上下文加载，不能扫描进平台的父容器。
@PropertySource("classpath:dify-defaults.properties")
public class DifyFeignConfig {

    @Bean
    public ErrorDecoder errorDecoder(com.dify.infra.console.manager.DifyAuthManager authManager) {
        return new DifyFeignErrorDecoder(authManager);
    }

    @Bean
    public Retryer retryer() {
        return new Retryer.Default(100, 1000, 5);
    }

    /**
     * Feign 使用 Apache HttpClient 5 连接池，取代默认的 JDK HttpURLConnection。
     * 高并发（100+）下避免连接耗尽导致 Connection reset。
     */
    @Bean
    public CloseableHttpClient feignHttpClient() {
        PoolingHttpClientConnectionManager cm = new PoolingHttpClientConnectionManager();
        cm.setMaxTotal(200);
        cm.setDefaultMaxPerRoute(100);
        return HttpClientBuilder.create()
                .setConnectionManager(cm)
                .evictIdleConnections(TimeValue.ofSeconds(300))
                .build();
    }
}
