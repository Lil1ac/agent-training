package com.agent.training.task.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.task.dto.PracticeTrial;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "agent-service-lab", contextId = "practiceTrialClient", path = "/internal/practice-authoring",
        url = "${spring.cloud.openfeign.client.config.taskAuthoringClient.url:}", configuration = FeignInnerConfig.class)
public interface PracticeTrialClient {
    @PostMapping("/trial")
    PracticeTrial.Answer trial(@RequestBody PracticeTrial.Request request);
}
