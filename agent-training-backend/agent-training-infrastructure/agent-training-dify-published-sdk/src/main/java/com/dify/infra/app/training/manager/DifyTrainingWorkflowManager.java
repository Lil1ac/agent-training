package com.dify.infra.app.training.manager;

import com.dify.infra.app.training.dto.TrainingWorkflowBlockingResponse;
import com.dify.infra.app.training.dto.TrainingWorkflowRequest;
import io.netty.channel.ChannelOption;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

import java.time.Duration;

/**
 * Manager for the Dify Training API (direct workflow execution).
 * <p>
 * Calls the custom /api/training/execute endpoint added to the Dify instance.
 * No API Key or Cookie authentication required — the endpoint is open
 * for local inter-service communication.
 */
@Slf4j
@Component
public class DifyTrainingWorkflowManager {

    @Value("${dify.training.base-url:${dify.api.base-url:http://localhost:5001}}")
    private String baseUrl;

    private WebClient webClient;

    @PostConstruct
    public void init() {
        String normalizedUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        ConnectionProvider provider = ConnectionProvider.builder("dify-training-pool")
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
                .baseUrl(normalizedUrl)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
                .build();
        log.info("[Training SDK] Initialized with base URL: {}", normalizedUrl);
    }

    /**
     * Execute a workflow (streaming SSE).
     *
     * @param request contains graph, inputs, userId
     * @return SSE event stream
     */
    public Flux<ServerSentEvent<String>> executeStream(TrainingWorkflowRequest request) {
        return webClient.post()
                .uri("/api/training/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(request)
                .retrieve()
                .onStatus(
                        status -> status.isError(),
                        response -> response.bodyToMono(String.class)
                                .flatMap(body -> {
                                    log.error("Training API error: status={}, body={}", response.statusCode(), body);
                                    return Mono.error(new RuntimeException("Training API error: " + response.statusCode() + " - " + body));
                                })
                )
                .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() {});
    }

    /**
     * Execute a workflow (blocking, returns final result).
     *
     * @param request contains graph, inputs, userId
     * @return complete execution result with outputs and node execution details
     */
    public Mono<TrainingWorkflowBlockingResponse> executeBlocking(TrainingWorkflowRequest request) {
        return webClient.post()
                .uri("/api/training/execute/blocking")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .retrieve()
                .onStatus(
                        status -> status.isError(),
                        response -> response.bodyToMono(String.class)
                                .flatMap(body -> {
                                    log.error("Training API blocking error: status={}, body={}", response.statusCode(), body);
                                    return Mono.error(new RuntimeException("Training API error: " + response.statusCode() + " - " + body));
                                })
                )
                .bodyToMono(TrainingWorkflowBlockingResponse.class);
    }
}
