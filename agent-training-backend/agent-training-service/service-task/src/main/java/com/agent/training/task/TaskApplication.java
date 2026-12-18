package com.agent.training.task;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
@EnableFeignClients(clients = {
        com.agent.training.user.client.AuditClient.class,
        com.agent.training.task.client.PracticeTrialClient.class,
        com.agent.training.resource.client.KnowledgeAccessClient.class,
        com.agent.training.model.client.PlatformModelClient.class, com.agent.training.task.client.TaskAuthoringClient.class})
@org.springframework.context.annotation.Import(com.agent.training.api.audit.FeignAuditRecorder.class)
@ComponentScan(basePackages = {"com.agent.training.task", "com.agent.training.common"})
@MapperScan("com.agent.training.task.mapper")
public class TaskApplication {
    public static void main(String[] args) {
        SpringApplication.run(TaskApplication.class, args);
    }
}
