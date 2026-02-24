package com.dify.infra.console.client;

import com.dify.infra.console.model.DifyWorkflowRun;
import com.dify.infra.console.response.DifyWorkflowRunListResponse;
import com.dify.infra.console.manager.DifyRunManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Slf4j
@Component
public class DifyExecutionClient {

    @Autowired
    private DifyRunManager runManager;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 获取工作流执行详情
     * @param appId 应用ID
     * @param runId 执行ID
     * @return 执行详情
     */
    public DifyWorkflowRun getWorkflowRun(String appId, String runId) {
        return runManager.getWorkflowRun(appId, runId);
    }

    /**
     * 获取工作流执行列表
     * @param appId 应用ID
     * @param page 页码
     * @param limit 每页限制
     * @return 执行列表
     */
    public List<DifyWorkflowRun> getWorkflowRuns(String appId, int page, int limit) {
        DifyWorkflowRunListResponse response = runManager.getWorkflowRuns(appId, page, limit, null);
        if (response != null && response.getData() != null) {
            return response.getData();
        }
        return Collections.emptyList();
    }
}

