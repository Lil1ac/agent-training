package com.agent.training.model.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.model.dto.PlatformModelBinding;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import java.util.UUID;

/** 平台模型目录的内部只读契约，不返回凭据。 */
@FeignClient(name = "agent-service-resource", contextId = "platformModelClient", path = "/internal/models", configuration = FeignInnerConfig.class)
public interface PlatformModelClient {
    @GetMapping("/llm/default")
    PlatformModelBinding defaultLlm();

    @GetMapping("/llm/selection/{id}")
    PlatformModelBinding resolveLlm(@PathVariable("id") UUID id);

    @GetMapping("/llm/by-name")
    PlatformModelBinding resolveChat(@RequestParam("provider") String provider, @RequestParam("model") String model);

    @GetMapping("/{type}/{id}")
    PlatformModelBinding resolve(@PathVariable("type") String type, @PathVariable("id") UUID id);
}
