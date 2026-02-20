package com.agent.training.execution;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@EnableFeignClients(basePackages = {"com.dify.infra.console.api", "com.agent.training"})
@ComponentScan(basePackages = {"com.agent.training.execution", "com.dify.infra", "com.agent.training.common"})
@MapperScan("com.agent.training.execution.mapper")
public class ExecutionApplication {
    public static void main(String[] args) {
        SpringApplication.run(ExecutionApplication.class, args);
    }
}

