package com.dify.infra.console.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

@Configuration
@PropertySource(value = "classpath:dify-defaults.properties", encoding = "UTF-8")
public class DifyInfraConfig {
}

