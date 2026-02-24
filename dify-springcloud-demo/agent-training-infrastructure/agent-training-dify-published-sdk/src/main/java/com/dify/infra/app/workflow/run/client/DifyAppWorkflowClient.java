package com.dify.infra.app.workflow.run.client;

import com.dify.infra.app.workflow.run.dto.StopTaskRequest;
import com.dify.infra.app.workflow.run.dto.StopTaskResponse;
import com.dify.infra.app.workflow.run.dto.WorkflowLogsQuery;
import com.dify.infra.app.workflow.run.dto.WorkflowLogsResponse;
import com.dify.infra.app.workflow.run.dto.WorkflowRunRequest;
import com.dify.infra.app.workflow.run.dto.WorkflowRunResponse;
import com.dify.infra.app.workflow.run.dto.WorkflowRunStatusResponse;
import com.dify.infra.app.workflow.run.dto.WorkflowStreamEvent;
import com.dify.infra.app.workflow.run.manager.DifyAppWorkflowManager;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Dify 发布态 Workflow 应用 Client（service-api）。
 * <p>
 * 鉴权方式：{@code Authorization: Bearer {APP_API_KEY}}，所有方法均需传入应用发布后的 API Key。
 * 提供阻塞（Blocking）与响应式（Mono/Flux）两种调用方式，业务层可按场景选择。
 * </p>
 *
 * @see com.dify.infra.app.workflow.run.dto.WorkflowRunRequest
 * @see com.dify.infra.app.workflow.run.dto.WorkflowLogsQuery
 * @see com.dify.infra.app.workflow.run.dto.StopTaskRequest
 */
@Component
public class DifyAppWorkflowClient {

    private final DifyAppWorkflowManager workflowManager;

    public DifyAppWorkflowClient(DifyAppWorkflowManager workflowManager) {
        this.workflowManager = workflowManager;
    }

    /**
     * 执行当前发布版本 Workflow（阻塞模式）。
     * 对应 API：POST /v1/workflows/run，response_mode=blocking。
     *
     * @param appApiKey 发布态应用 API Key
     * @param request   请求体（inputs、response_mode、user 等，可含 traceId 透传）
     * @return 完整执行结果（workflow_run_id、task_id、data 等）
     */
    public WorkflowRunResponse runWorkflowBlocking(String appApiKey, WorkflowRunRequest request) {
        return workflowManager.runWorkflow(appApiKey, request).block();
    }

    /**
     * 执行当前发布版本 Workflow（流式 SSE）。
     * 对应 API：POST /v1/workflows/run，response_mode=streaming。
     *
     * @param appApiKey 发布态应用 API Key
     * @param request   请求体（需设 response_mode=streaming、user 等）
     * @return SSE 流，事件类型含 workflow_started、node_started、text_chunk、node_finished、workflow_finished 等
     */
    public Flux<ServerSentEvent<WorkflowStreamEvent>> runWorkflowStream(String appApiKey, WorkflowRunRequest request) {
        return workflowManager.runWorkflowStream(appApiKey, request);
    }

    /**
     * 执行指定版本 Workflow（阻塞模式）。
     * 对应 API：POST /v1/workflows/:workflow_id/run。用于任务绑定固定发布版本的场景。
     *
     * @param appApiKey  发布态应用 API Key
     * @param workflowId 工作流版本 ID（从 Dify 版本历史复制）
     * @param request    请求体
     * @return 完整执行结果
     */
    public WorkflowRunResponse runWorkflowByIdBlocking(String appApiKey, String workflowId, WorkflowRunRequest request) {
        return workflowManager.runWorkflowById(appApiKey, workflowId, request).block();
    }

    /**
     * 执行指定版本 Workflow（流式 SSE）。
     * 对应 API：POST /v1/workflows/:workflow_id/run，response_mode=streaming。
     *
     * @param appApiKey  发布态应用 API Key
     * @param workflowId 工作流版本 ID
     * @param request    请求体
     * @return SSE 流
     */
    public Flux<ServerSentEvent<WorkflowStreamEvent>> runWorkflowByIdStream(String appApiKey, String workflowId, WorkflowRunRequest request) {
        return workflowManager.runWorkflowByIdStream(appApiKey, workflowId, request);
    }

    /**
     * 根据 workflow 执行 ID 获取单次运行状态与结果（阻塞）。
     * 对应 API：GET /v1/workflows/run/:workflow_run_id。
     *
     * @param appApiKey     发布态应用 API Key
     * @param workflowRunId 运行 ID（可从流式返回或 run 响应中获取）
     * @return 状态、inputs、outputs、error、elapsed_time 等
     */
    public WorkflowRunStatusResponse getWorkflowRunBlocking(String appApiKey, String workflowRunId) {
        return workflowManager.getWorkflowRun(appApiKey, workflowRunId).block();
    }

    /**
     * 停止正在运行的流式任务（阻塞）。
     * 对应 API：POST /v1/workflows/tasks/:task_id/stop。user 必须与发起 run 时一致。
     *
     * @param appApiKey 发布态应用 API Key
     * @param taskId   任务 ID（从流式 SSE 的 event 中获取）
     * @param request  请求体，需包含 user
     * @return 固定 result=success
     */
    public StopTaskResponse stopWorkflowTaskBlocking(String appApiKey, String taskId, StopTaskRequest request) {
        return workflowManager.stopWorkflowTask(appApiKey, taskId, request).block();
    }

    /**
     * 分页查询 Workflow 执行日志（阻塞）。
     * 对应 API：GET /v1/workflows/logs。可按用户、状态、关键词过滤。
     *
     * @param appApiKey 发布态应用 API Key
     * @param query     查询条件（keyword、status、createdByEndUserSessionId、page、limit 等）
     * @return 分页结果（data、total、has_more）
     */
    public WorkflowLogsResponse listWorkflowLogsBlocking(String appApiKey, WorkflowLogsQuery query) {
        return workflowManager.listWorkflowLogs(appApiKey, query).block();
    }

    /**
     * 根据 workflow 执行 ID 获取单次运行状态与结果（响应式）。
     * 对应 API：GET /v1/workflows/run/:workflow_run_id。
     */
    public Mono<WorkflowRunStatusResponse> getWorkflowRun(String appApiKey, String workflowRunId) {
        return workflowManager.getWorkflowRun(appApiKey, workflowRunId);
    }

    /**
     * 停止正在运行的流式任务（响应式）。
     * 对应 API：POST /v1/workflows/tasks/:task_id/stop。
     */
    public Mono<StopTaskResponse> stopWorkflowTask(String appApiKey, String taskId, StopTaskRequest request) {
        return workflowManager.stopWorkflowTask(appApiKey, taskId, request);
    }

    /**
     * 分页查询 Workflow 执行日志（响应式）。
     * 对应 API：GET /v1/workflows/logs。
     */
    public Mono<WorkflowLogsResponse> listWorkflowLogs(String appApiKey, WorkflowLogsQuery query) {
        return workflowManager.listWorkflowLogs(appApiKey, query);
    }
}
