package com.agent.training.execution;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
@EnableFeignClients(clients = {com.agent.training.task.client.TaskClient.class, com.agent.training.user.client.AuditClient.class,
        com.agent.training.execution.client.LabRunAuditClient.class, com.agent.training.user.client.RunNotificationClient.class})
@org.springframework.context.annotation.Import(com.agent.training.api.audit.FeignAuditRecorder.class)
@ComponentScan(basePackages = {"com.agent.training.execution", "com.agent.training.common"})
@MapperScan("com.agent.training.execution.mapper")
public class ExecutionApplication {
    public static void main(String[] args) {
        SpringApplication.run(ExecutionApplication.class, args);
    }
}

