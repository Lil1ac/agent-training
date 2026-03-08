package com.dify.infra.console.client;

import com.dify.infra.console.model.DifyWorkflowDraft;
import com.dify.infra.console.response.DifyWorkflowSyncResponse;
import com.dify.infra.console.response.DifyWorkflowRunResponse;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.dify.infra.console.manager.DifyWorkflowManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;

import reactor.core.publisher.Flux;

@Slf4j
@Component
public class DifyWorkflowClient {

    @Autowired
    private DifyWorkflowManager workflowManager;

    /**
     * 获取工作流草稿
     * @param appId 应用ID
     * @return 工作流草稿
     */
    public DifyWorkflowDraft getWorkflowDraft(String appId) {
        DifyWorkflowDraft result = workflowManager.getWorkflowDraft(appId);
        log.info("[SDK DifyWorkflowClient] 获取到的工作流草稿: {}", result);
        return result;
    }

    /**
     * 同步工作流草稿
     * @param appId 应用ID
     * @param draft 草稿模型
     * @return 同步后的结果
     */
    public DifyWorkflowSyncResponse syncWorkflowDraft(String appId, DifyWorkflowDraft draft) {
        DifyWorkflowSyncResponse result = workflowManager.syncWorkflowDraft(appId, draft);
        log.info("[SDK DifyWorkflowClient] 同步结果: {}", result);
        return result;
    }

    /**
     * 执行工作流草稿
     * @param appId 应用ID
     * @param request 请求参数
     * @return 执行结果
     */
    public DifyWorkflowRunResponse runWorkflowDraft(String appId, DifyWorkflowRunRequest request) {
        return workflowManager.runWorkflowDraft(appId, request);
    }

    /**
     * 执行工作流草稿 (Flux 流式)
     * @param appId 应用ID
     * @param request 请求参数
     * @return Flux<ServerSentEvent<String>> SSE流
     */
    public Flux<ServerSentEvent<String>> runWorkflowDraftFlux(String appId, DifyWorkflowRunRequest request) {
        return workflowManager.runWorkflowDraftFlux(appId, request);
    }

    /**
     * 执行工作流草稿 (Flux 流式)，按 appMode 选择 Dify API 路径（advanced-chat 使用 /advanced-chat/workflows/draft/run）
     * @param appId 应用ID
     * @param request 请求参数
     * @param appMode Dify 应用模式，如 "advanced-chat"、"workflow"
     * @return Flux<ServerSentEvent<String>> SSE流
     */
    public Flux<ServerSentEvent<String>> runWorkflowDraftFlux(String appId, DifyWorkflowRunRequest request, String appMode) {
        return workflowManager.runWorkflowDraftFlux(appId, request, appMode);
    }
}

