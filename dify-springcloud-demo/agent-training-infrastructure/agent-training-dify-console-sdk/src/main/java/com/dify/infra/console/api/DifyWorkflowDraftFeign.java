package com.dify.infra.console.api;

import com.dify.infra.console.config.DifyFeignConfig;
import com.dify.infra.console.model.DifyWorkflowDraft;
import com.dify.infra.console.response.DifyWorkflowSyncResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

// 分组 A：草稿管理（供 Workflow 服务调用）
@FeignClient(name = "dify-workflow-draft-api", url = "${dify.api.base-url}", configuration = DifyFeignConfig.class)
public interface DifyWorkflowDraftFeign {
    
    // 获取工作流草稿
    @GetMapping(value = "/console/api/apps/{appId}/workflows/draft", 
                produces = MediaType.APPLICATION_JSON_VALUE)
    DifyWorkflowDraft getWorkflowDraft(@PathVariable("appId") String appId);
    
    // 同步工作流草稿
    @PostMapping(value = "/console/api/apps/{appId}/workflows/draft", 
                consumes = MediaType.APPLICATION_JSON_VALUE,
                produces = MediaType.APPLICATION_JSON_VALUE)
    DifyWorkflowSyncResponse syncWorkflowDraft(@PathVariable("appId") String appId, 
                                         @RequestBody DifyWorkflowDraft requestBody);
}

