package com.dify.infra.console.config;

import feign.Retryer;
import feign.codec.ErrorDecoder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

@Configuration
@PropertySource("classpath:dify-defaults.properties")
public class DifyFeignConfig {

    @Bean
    public ErrorDecoder errorDecoder() {
        return new DifyFeignErrorDecoder();
    }

    @Bean
    public Retryer retryer() {
        // 初始间隔 100ms，最大间隔 1s，最大重试 5 次
        return new Retryer.Default(100, 1000, 5);
    }
}
