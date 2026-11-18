package com.dify.infra.console.client;

import com.dify.infra.console.manager.DifyWorkflowManager;
import com.dify.infra.console.model.DifyWorkflowDraft;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 读取 Dify 草稿供教师导入任务模板。 */
@Component
@RequiredArgsConstructor
public class DifyWorkflowClient {
    private final DifyWorkflowManager workflowManager;

    public DifyWorkflowDraft getWorkflowDraft(String appId) {
        return workflowManager.getWorkflowDraft(appId);
    }
}
