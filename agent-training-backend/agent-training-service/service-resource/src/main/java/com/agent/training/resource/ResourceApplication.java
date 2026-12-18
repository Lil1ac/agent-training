package com.agent.training.resource;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;
import org.mybatis.spring.annotation.MapperScan;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
@ComponentScan(basePackages = {"com.agent.training.resource", "com.agent.training.common"})
@MapperScan("com.agent.training.resource.mapper")
@EnableFeignClients(basePackages = {"com.agent.training.task.client"})
public class ResourceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ResourceApplication.class, args);
    }
}
