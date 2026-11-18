package com.dify.infra.console.api;

import com.dify.infra.console.config.DifyFeignConfig;
import com.dify.infra.console.config.DifyAuthenticatedFeignConfig;
import com.dify.infra.console.model.DifyWorkflowDraft;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

// 读取草稿供教师导入任务模板。
@FeignClient(name = "dify-workflow-draft-api", url = "${dify.api.base-url}",
        configuration = {DifyFeignConfig.class, DifyAuthenticatedFeignConfig.class})
public interface DifyWorkflowDraftFeign {

    // 获取工作流草稿
    @GetMapping(value = "/console/api/apps/{appId}/workflows/draft",
                produces = MediaType.APPLICATION_JSON_VALUE)
    DifyWorkflowDraft getWorkflowDraft(@PathVariable("appId") String appId);
}
