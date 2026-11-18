package com.dify.infra.console.manager;

import com.dify.infra.console.api.DifyWorkflowDraftFeign;
import com.dify.infra.console.model.DifyWorkflowDraft;
import com.dify.infra.console.support.AuthRefreshedException;
import com.dify.infra.console.support.RetryOnAuthRefresh;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RetryOnAuthRefresh
@RequiredArgsConstructor
public class DifyWorkflowManager {
    private final DifyWorkflowDraftFeign draftFeign;

    /**
     * 获取工作流草稿
     * @param appId 应用ID
     * @return 工作流草稿
     */
    public DifyWorkflowDraft getWorkflowDraft(String appId) {
        try {
            log.info("获取工作流草稿 - App ID: {}", appId);
            return draftFeign.getWorkflowDraft(appId);
        } catch (AuthRefreshedException e) {
            throw e;
        } catch (Exception e) {
            log.error("获取工作流草稿失败: {}", e.getMessage(), e);
            throw new RuntimeException("获取工作流草稿失败: " + e.getMessage());
        }
    }
}
