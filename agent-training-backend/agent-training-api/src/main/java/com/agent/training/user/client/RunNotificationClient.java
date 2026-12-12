package com.agent.training.user.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.user.dto.ArchivedRunNotice;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import java.util.UUID;

@FeignClient(name="agent-service-user", contextId="runNotificationClient", configuration=FeignInnerConfig.class)
public interface RunNotificationClient {
    @PostMapping("/internal/run-notifications")
    UUID deliver(@RequestBody ArchivedRunNotice notice);
}
