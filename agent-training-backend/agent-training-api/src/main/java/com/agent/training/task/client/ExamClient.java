package com.agent.training.task.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.task.dto.ExamDefinition;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@FeignClient(
        name = "agent-service-task",
        contextId = "examClient",
        path = "/internal/exams",
        configuration = FeignInnerConfig.class)
public interface ExamClient {
    @GetMapping("/{id}")
    ExamDefinition get(@PathVariable("id") UUID id);
}
