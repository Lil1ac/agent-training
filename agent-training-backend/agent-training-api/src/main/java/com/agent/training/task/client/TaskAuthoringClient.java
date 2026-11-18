package com.agent.training.task.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.task.dto.TaskAuthoringRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "agent-service-lab", contextId = "taskAuthoringClient", path = "/internal/task-authoring",
        configuration = FeignInnerConfig.class)
public interface TaskAuthoringClient {
    @PostMapping("/generate")
    TaskAuthoringRequest.Result generate(@RequestBody TaskAuthoringRequest request);
}
