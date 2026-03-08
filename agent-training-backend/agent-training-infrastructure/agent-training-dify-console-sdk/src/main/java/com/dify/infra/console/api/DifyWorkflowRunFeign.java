package com.dify.infra.console.api;

import com.dify.infra.console.config.DifyFeignConfig;
import com.dify.infra.console.response.DifyWorkflowRunResponse;
import com.dify.infra.console.model.DifyWorkflowRun;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.dify.infra.console.response.DifyWorkflowRunListResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

// 分组 B：运行与详情（供 Workflow 服务调用）
@FeignClient(name = "dify-workflow-run-api", url = "${dify.api.base-url}", configuration = DifyFeignConfig.class)
public interface DifyWorkflowRunFeign {


    // 执行高级聊天工作流
    @PostMapping(value = "/console/api/advanced-chat/workflows/{workflowId}/execute", 
                 consumes = MediaType.APPLICATION_JSON_VALUE,
                 produces = "text/event-stream")
    String executeAdvancedChatWorkflow(@PathVariable("workflowId") String workflowId, 
                                      @RequestBody DifyWorkflowRunRequest requestBody);

    // 执行工作流草稿（流式）
    @PostMapping(value = "/console/api/apps/{appId}/workflows/draft/run", 
                 consumes = MediaType.APPLICATION_JSON_VALUE,
                 produces = "text/event-stream")
    String runWorkflowDraftStream(@PathVariable("appId") String appId, 
                                 @RequestBody DifyWorkflowRunRequest requestBody);


    // 执行工作流草稿（阻塞式）
    @PostMapping(value = "/console/api/apps/{appId}/workflows/draft/run",
                 consumes = MediaType.APPLICATION_JSON_VALUE,
                 produces = MediaType.APPLICATION_JSON_VALUE)
    DifyWorkflowRunResponse runWorkflowDraft(@PathVariable("appId") String appId,
                                        @RequestBody DifyWorkflowRunRequest requestBody);

    // 获取工作流运行详情
    @GetMapping(value = "/console/api/apps/{appId}/workflow-runs/{runId}",
                produces = MediaType.APPLICATION_JSON_VALUE)
    DifyWorkflowRun getWorkflowRun(@PathVariable("appId") String appId,
                                       @PathVariable("runId") String runId);

    // 获取工作流运行列表
    @GetMapping(value = "/console/api/apps/{appId}/workflow-runs",
                produces = MediaType.APPLICATION_JSON_VALUE)
    DifyWorkflowRunListResponse getWorkflowRuns(@PathVariable("appId") String appId,
                                        @RequestParam(value = "page", required = false, defaultValue = "1") int page,
                                        @RequestParam(value = "limit", required = false, defaultValue = "20") int limit,
                                        @RequestParam(value = "keyword", required = false) String keyword);
}

