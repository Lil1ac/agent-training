package com.agent.training.task;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@EnableFeignClients(clients = {
        com.agent.training.dify.client.DifyAdminClient.class, com.agent.training.user.client.AuditClient.class,
        com.agent.training.dify.client.KnowledgeAccessClient.class,
        com.agent.training.model.client.PlatformModelClient.class, com.agent.training.task.client.TaskAuthoringClient.class,
        com.dify.infra.console.api.DifyAppFeign.class, com.dify.infra.console.api.DifyAuthFeign.class,
        com.dify.infra.console.api.DifyWorkflowDraftFeign.class})
@org.springframework.context.annotation.Import(com.agent.training.api.audit.FeignAuditRecorder.class)
@ComponentScan(basePackages = {"com.agent.training.task", "com.agent.training.common", "com.dify.infra.console"})
@MapperScan("com.agent.training.task.mapper")
public class TaskApplication {
    public static void main(String[] args) {
        SpringApplication.run(TaskApplication.class, args);
    }
}

