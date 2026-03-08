package com.agent.training.user.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.user.dto.UserDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

import java.util.UUID;

/**
 * User 服务 Feign 客户端
 */
@FeignClient(name = "agent-service-user", contextId = "userClient", path = "/api/users", configuration = FeignInnerConfig.class)
public interface UserClient {

    @GetMapping("/{id}")
    UserDTO getUser(@PathVariable("id") UUID id);
}

