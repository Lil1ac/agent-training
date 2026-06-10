package com.dify.infra.console.manager;

import com.dify.infra.console.model.DifyWorkflowDraft;
import com.dify.infra.console.response.DifyWorkflowSyncResponse;
import com.dify.infra.console.request.DifyWorkflowRunRequest;

import com.dify.infra.console.api.DifyWorkflowDraftFeign;
import com.dify.infra.console.api.DifyWorkflowRunFeign;
import com.dify.infra.console.config.DifyAuthExchangeFilterFunction;
import com.dify.infra.console.support.AuthRefreshedException;
import com.dify.infra.console.support.RetryOnAuthRefresh;
import io.netty.channel.ChannelOption;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import jakarta.annotation.PostConstruct;

@Slf4j
@Component
@RetryOnAuthRefresh
public class DifyWorkflowManager {

    @Value("${dify.api.base-url}")
    private String difyApiUrl;

    private WebClient webClient;

    @Autowired
    private DifyWorkflowDraftFeign draftFeign;

    @Autowired
    private DifyWorkflowRunFeign runFeign;

    @Autowired
    private DifyAuthExchangeFilterFunction authFilter;

    @PostConstruct
    public void init() {
        ConnectionProvider provider = ConnectionProvider.builder("dify-console-pool")
                .maxConnections(200)
                .pendingAcquireMaxCount(200)
                .pendingAcquireTimeout(Duration.ofSeconds(60))
                .maxIdleTime(Duration.ofSeconds(300))
                .maxLifeTime(Duration.ofSeconds(600))
                .build();
        HttpClient httpClient = HttpClient.create(provider)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 10000)
                .responseTimeout(Duration.ofMinutes(30));
        this.webClient = WebClient.builder()
                .baseUrl(difyApiUrl)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .filter(authFilter)
                .build();
    }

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

    /**
     * 同步工作流草稿
     * @param appId 应用ID
     * @param workflowDraftParams 工作流草稿参数
     * @return 同步结果
     */
    public DifyWorkflowSyncResponse syncWorkflowDraft(String appId, DifyWorkflowDraft workflowDraftParams) {
        try {
            log.info("同步工作流草稿 - App ID: {}, 草稿参数: {}", appId, workflowDraftParams);
            return draftFeign.syncWorkflowDraft(appId, workflowDraftParams);
        } catch (AuthRefreshedException e) {
            throw e;
        } catch (Exception e) {
            log.error("同步工作流草稿失败: {}", e.getMessage(), e);
            throw new RuntimeException("同步工作流草稿失败: " + e.getMessage());
        }
    }

    /** advanced-chat 时使用 /advanced-chat/workflows/draft/run，否则 /workflows/draft/run */
    private static final String APP_MODE_ADVANCED_CHAT = "advanced-chat";

    /**
     * 执行工作流草稿（Flux 流式）
     * @param appId 应用ID
     * @param request 请求参数
     * @return Flux<ServerSentEvent<String>> SSE流
     */
    public Flux<ServerSentEvent<String>> runWorkflowDraftFlux(String appId, DifyWorkflowRunRequest request) {
        return runWorkflowDraftFlux(appId, request, null);
    }

    /**
     * 执行工作流草稿（Flux 流式），按 appMode 选择 Dify 路径
     * @param appId 应用ID
     * @param request 请求参数
     * @param appMode Dify 应用模式：advanced-chat 使用 /advanced-chat/workflows/draft/run，否则 /workflows/draft/run
     * @return Flux<ServerSentEvent<String>> SSE流
     */
    public Flux<ServerSentEvent<String>> runWorkflowDraftFlux(String appId, DifyWorkflowRunRequest request, String appMode) {
        log.info("执行工作流草稿(Flux) - App ID: {}, appMode: {}, Request: {}", appId, appMode, request);
        request.setResponseMode("streaming");
        boolean advancedChat = APP_MODE_ADVANCED_CHAT.equals(appMode);
        String path = advancedChat
                ? "/console/api/apps/" + appId + "/advanced-chat/workflows/draft/run"
                : "/console/api/apps/" + appId + "/workflows/draft/run";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response ->
                        response.bodyToMono(String.class)
                                .defaultIfEmpty("(empty body)")
                                .flatMap(body -> {
                                    log.error("Dify 工作流执行失败 - App ID: {}, Status: {}, Body: {}",
                                            appId, response.statusCode().value(), body);
                                    return Mono.error(WebClientResponseException.create(
                                            response.statusCode().value(),
                                            response.statusCode().toString(),
                                            response.headers().asHttpHeaders(),
                                            body.getBytes(StandardCharsets.UTF_8),
                                            StandardCharsets.UTF_8));
                                }))
                .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() {});
    }
    
    /**
     * 执行工作流草稿
     * @param appId 应用ID
     * @param request 请求参数
     * @return 响应结果
     */
    public com.dify.infra.console.response.DifyWorkflowRunResponse runWorkflowDraft(String appId, DifyWorkflowRunRequest request) {
         try {
            log.info("执行工作流草稿 - App ID: {}, Request: {}", appId, request);
            return runFeign.runWorkflowDraft(appId, request);
        } catch (AuthRefreshedException e) {
            throw e;
        } catch (Exception e) {
            log.error("执行工作流草稿失败: {}", e.getMessage(), e);
            throw new RuntimeException("执行工作流草稿失败: " + e.getMessage());
        }
    }
}
