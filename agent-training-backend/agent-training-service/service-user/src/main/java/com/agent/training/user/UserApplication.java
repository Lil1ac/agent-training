package com.agent.training.user;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.mybatis.spring.annotation.MapperScan;

@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients(basePackages = {"com.dify.infra.console.api", "com.agent.training"})
@MapperScan("com.agent.training.user.mapper")
@org.springframework.context.annotation.ComponentScan(basePackages = {"com.agent.training.user", "com.agent.training.common", "com.dify.infra"})
public class UserApplication {
    public static void main(String[] args) {
        SpringApplication.run(UserApplication.class, args);
    }
}
