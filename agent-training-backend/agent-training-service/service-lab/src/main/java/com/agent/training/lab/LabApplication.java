package com.agent.training.lab;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@ComponentScan(basePackages = {"com.agent.training.lab", "com.agent.training.common"})
@EnableFeignClients(clients = {com.agent.training.task.client.TaskClient.class, com.agent.training.task.client.ExamClient.class,
        com.agent.training.user.client.AuditClient.class, com.agent.training.execution.client.ExecutionClient.class,
        com.agent.training.workflow.client.NodeRuntimeClient.class,
        com.agent.training.resource.client.PracticeDataClient.class,
        com.agent.training.resource.client.KnowledgeAccessClient.class, com.agent.training.model.client.PlatformModelClient.class})
@org.springframework.context.annotation.Import(com.agent.training.api.audit.FeignAuditRecorder.class)
@MapperScan("com.agent.training.lab.common.progress.mapper")
public class LabApplication {

    public static void main(String[] args) {
        SpringApplication.run(LabApplication.class, args);
    }
}
