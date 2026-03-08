package com.agent.training.lab;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@ComponentScan(basePackages = {"com.agent.training.lab", "com.agent.training.common", "com.dify.infra"})
@EnableFeignClients(basePackages = {"com.agent.training.task.client", "com.agent.training.user.client", "com.agent.training.execution.client", "com.dify.infra.console.api"})
@MapperScan({"com.agent.training.lab.workflow.mapper", "com.agent.training.lab.standard.mapper", "com.agent.training.lab.pool.mapper", "com.agent.training.lab.common.progress.mapper"})
public class LabApplication {

    public static void main(String[] args) {
        SpringApplication.run(LabApplication.class, args);
    }
}
