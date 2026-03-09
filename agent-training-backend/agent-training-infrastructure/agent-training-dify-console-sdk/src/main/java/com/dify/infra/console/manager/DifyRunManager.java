package com.dify.infra.console.manager;

import com.dify.infra.console.api.DifyWorkflowRunFeign;
import com.dify.infra.console.model.DifyWorkflowRun;
import com.dify.infra.console.response.DifyWorkflowRunListResponse;
import com.dify.infra.console.support.AuthRefreshedException;
import com.dify.infra.console.support.RetryOnAuthRefresh;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RetryOnAuthRefresh
public class DifyRunManager {

    @Autowired
    private DifyWorkflowRunFeign runFeign;

    /**
     * 获取工作流执行结果 (Console API)
     * @param appId 应用ID
     * @param runId 运行ID
     * @return 执行详情
     */
    public DifyWorkflowRun getWorkflowRun(String appId, String runId) {
        try {
            log.info("获取工作流执行结果 (Console API) - AppId: {}, RunId: {}", appId, runId);
            return runFeign.getWorkflowRun(appId, runId);
        } catch (AuthRefreshedException e) {
            throw e;
        } catch (Exception e) {
            log.error("获取工作流执行结果失败: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to get workflow run: " + e.getMessage());
        }
    }

    /**
     * 获取工作流执行列表
     * @param appId 应用ID
     * @param page 页码
     * @param limit 每页数量
     * @param keyword 关键词
     * @return 执行列表
     */
    public DifyWorkflowRunListResponse getWorkflowRuns(String appId, int page, int limit, String keyword) {
        try {
            log.info("获取工作流执行列表 - AppId: {}, Page: {}, Limit: {}", appId, page, limit);
            return runFeign.getWorkflowRuns(appId, page, limit, keyword);
        } catch (AuthRefreshedException e) {
            throw e;
        } catch (Exception e) {
            log.error("获取工作流执行列表失败: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to get workflow runs: " + e.getMessage());
        }
    }

}

