package com.agent.training.dify.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.dify.infra.console.model.DifyApp;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

/**
 * Feign 客户端，调用 service-dify-admin 的 Dify 应用管理接口（如获取应用列表）。
 */
@FeignClient(name = "agent-service-dify-admin", contextId = "difyAdminClient", path = "/api/app", configuration = FeignInnerConfig.class)
public interface DifyAdminClient {

    @GetMapping("/app-list")
    List<DifyApp> getAppList();
}
