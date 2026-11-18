package com.agent.training.dify;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;
import org.mybatis.spring.annotation.MapperScan;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
@ComponentScan(basePackages = {"com.agent.training.dify", "com.agent.training.common", "com.dify.infra"})
@MapperScan("com.agent.training.dify.mapper")
@EnableFeignClients(basePackages = {"com.agent.training.task.client", "com.dify.infra.console.api"})
public class DifyAdminApplication {

    public static void main(String[] args) {
        SpringApplication.run(DifyAdminApplication.class, args);
    }
}
