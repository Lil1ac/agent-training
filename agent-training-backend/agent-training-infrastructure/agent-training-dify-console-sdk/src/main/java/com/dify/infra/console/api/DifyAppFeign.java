package com.dify.infra.console.api;

import com.dify.infra.console.config.DifyFeignConfig;
import com.dify.infra.console.config.DifyAuthenticatedFeignConfig;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@FeignClient(name = "dify-app-api", url = "${dify.api.base-url}",
        configuration = {DifyFeignConfig.class, DifyAuthenticatedFeignConfig.class})
public interface DifyAppFeign {
    
    // 获取应用列表（Dify 分页：page, limit，响应含 total, has_more, data）
    @GetMapping(value = "/console/api/apps",
                produces = MediaType.APPLICATION_JSON_VALUE)
    Map<String, Object> getApps(
            @RequestParam(value = "page", required = false, defaultValue = "1") int page,
            @RequestParam(value = "limit", required = false, defaultValue = "20") int limit);
    
    // 创建应用
    @PostMapping(value = "/console/api/apps", 
                 consumes = MediaType.APPLICATION_JSON_VALUE,
                 produces = MediaType.APPLICATION_JSON_VALUE)
    Map<String, Object> createApp(@RequestBody Map<String, Object> requestBody);
    
    // 创建应用API密钥
    @PostMapping(value = "/console/api/apps/{appId}/api-keys", 
                 consumes = MediaType.APPLICATION_JSON_VALUE,
                 produces = MediaType.APPLICATION_JSON_VALUE)
    Map<String, Object> createAppApiKey(@PathVariable("appId") String appId, 
                                       @RequestBody Map<String, Object> requestBody);

    // 删除应用
    @DeleteMapping(value = "/console/api/apps/{appId}",
                   produces = MediaType.APPLICATION_JSON_VALUE)
    Map<String, Object> deleteApp(@PathVariable("appId") String appId);
}
