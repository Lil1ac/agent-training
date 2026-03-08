package com.dify.infra.app.workflow.run.manager;

import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import com.dify.infra.app.workflow.run.dto.StopTaskRequest;
import com.dify.infra.app.workflow.run.dto.StopTaskResponse;
import com.dify.infra.app.workflow.run.dto.WorkflowLogsQuery;
import com.dify.infra.app.workflow.run.dto.WorkflowLogsResponse;
import com.dify.infra.app.workflow.run.dto.WorkflowRunRequest;
import com.dify.infra.app.workflow.run.dto.WorkflowRunResponse;
import com.dify.infra.app.workflow.run.dto.WorkflowRunStatusResponse;
import com.dify.infra.app.workflow.run.dto.WorkflowStreamEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Dify 发布态 Workflow 应用 API（service-api）。
 */
@Slf4j
@Component
public class DifyAppWorkflowManager extends DifyAppApiSupport {

    public DifyAppWorkflowManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    public Mono<WorkflowRunResponse> runWorkflow(String appApiKey, WorkflowRunRequest request) {
        if (request.getResponseMode() == null) {
            request.setResponseMode("blocking");
        }

        String path = "/workflows/run";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .headers(h -> { if (StringUtils.hasText(request.getTraceId())) h.set("X-Trace-Id", request.getTraceId()); })
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(WorkflowRunResponse.class);
    }

    public Flux<ServerSentEvent<WorkflowStreamEvent>> runWorkflowStream(String appApiKey, WorkflowRunRequest request) {
        if (request.getResponseMode() == null) {
            request.setResponseMode("streaming");
        }

        String path = "/workflows/run";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .header("Authorization", "Bearer " + appApiKey)
                .headers(h -> { if (StringUtils.hasText(request.getTraceId())) h.set("X-Trace-Id", request.getTraceId()); })
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<WorkflowStreamEvent>>() {});
    }

    public Mono<WorkflowRunResponse> runWorkflowById(String appApiKey, String workflowId, WorkflowRunRequest request) {
        if (request.getResponseMode() == null) {
            request.setResponseMode("blocking");
        }

        String path = "/workflows/{workflow_id}/run";
        return webClient.post()
                .uri("/workflows/{workflowId}/run", workflowId)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .headers(h -> { if (StringUtils.hasText(request.getTraceId())) h.set("X-Trace-Id", request.getTraceId()); })
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(WorkflowRunResponse.class);
    }

    public Flux<ServerSentEvent<WorkflowStreamEvent>> runWorkflowByIdStream(String appApiKey, String workflowId, WorkflowRunRequest request) {
        if (request.getResponseMode() == null) {
            request.setResponseMode("streaming");
        }

        String path = "/workflows/{workflow_id}/run";
        return webClient.post()
                .uri("/workflows/{workflowId}/run", workflowId)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .header("Authorization", "Bearer " + appApiKey)
                .headers(h -> { if (StringUtils.hasText(request.getTraceId())) h.set("X-Trace-Id", request.getTraceId()); })
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<WorkflowStreamEvent>>() {});
    }

    public Mono<WorkflowRunStatusResponse> getWorkflowRun(String appApiKey, String workflowRunId) {
        String path = "/workflows/run/{workflow_run_id}";
        return webClient.get()
                .uri("/workflows/run/{workflowRunId}", workflowRunId)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(WorkflowRunStatusResponse.class);
    }

    public Mono<StopTaskResponse> stopWorkflowTask(String appApiKey, String taskId, StopTaskRequest request) {
        String path = "/workflows/tasks/{task_id}/stop";
        return webClient.post()
                .uri("/workflows/tasks/{taskId}/stop", taskId)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(StopTaskResponse.class);
    }

    public Mono<WorkflowLogsResponse> listWorkflowLogs(String appApiKey, WorkflowLogsQuery query) {
        String path = "/workflows/logs";
        return webClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path(path);
                    if (query != null) {
                        if (StringUtils.hasText(query.getKeyword())) {
                            uriBuilder.queryParam("keyword", query.getKeyword());
                        }
                        if (StringUtils.hasText(query.getStatus())) {
                            uriBuilder.queryParam("status", query.getStatus());
                        }
                        if (query.getPage() != null) {
                            uriBuilder.queryParam("page", query.getPage());
                        }
                        if (query.getLimit() != null) {
                            uriBuilder.queryParam("limit", query.getLimit());
                        }
                        if (StringUtils.hasText(query.getCreatedByEndUserSessionId())) {
                            uriBuilder.queryParam("created_by_end_user_session_id", query.getCreatedByEndUserSessionId());
                        }
                        if (StringUtils.hasText(query.getCreatedByAccount())) {
                            uriBuilder.queryParam("created_by_account", query.getCreatedByAccount());
                        }
                    }
                    return uriBuilder.build();
                })
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(WorkflowLogsResponse.class);
    }
}
