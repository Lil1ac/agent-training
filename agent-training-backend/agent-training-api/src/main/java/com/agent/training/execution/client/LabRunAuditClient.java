package com.agent.training.execution.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.execution.dto.RunAuditPayload;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@FeignClient(name = "agent-service-lab", contextId = "labRunAuditClient", configuration = FeignInnerConfig.class)
public interface LabRunAuditClient {
    @GetMapping("/internal/run-audits/{id}")
    RunAuditPayload read(@PathVariable("id") UUID id);

    @PostMapping("/internal/run-audits/{id}/persisted")
    UUID persisted(@PathVariable("id") UUID id);
}
