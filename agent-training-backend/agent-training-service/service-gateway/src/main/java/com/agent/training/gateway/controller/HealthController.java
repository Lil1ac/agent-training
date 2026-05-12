package com.agent.training.gateway.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/agent/api/health")
@Tag(name = "系统健康", description = "基础设施连接状态检查")
public class HealthController {

    private final DiscoveryClient discoveryClient;
    private final WebClient.Builder webClientBuilder;

    public HealthController(DiscoveryClient discoveryClient,
                            @Qualifier("loadBalancedWebClientBuilder") WebClient.Builder webClientBuilder) {
        this.discoveryClient = discoveryClient;
        this.webClientBuilder = webClientBuilder;
    }

    @Operation(summary = "获取系统接口状态")
    @GetMapping("/status")
    public Mono<Map<String, Object>> getStatus() {
        Map<String, Object> result = new LinkedHashMap<>();

        // Gateway — always "up" if this controller responds
        result.put("gateway", status(true, null));

        // Nacos — check if services are discoverable
        boolean nacosOk = checkNacos();
        result.put("nacos", status(nacosOk, nacosOk ? null : "无可用服务实例"));

        // Dify — call service-dify-admin test-connection
        return checkDify()
                .map(difyOk -> {
                    result.put("dify", status(difyOk, difyOk ? null : "Dify 连接失败"));
                    return result;
                })
                .defaultIfEmpty(result);
    }

    private boolean checkNacos() {
        try {
            List<String> services = discoveryClient.getServices();
            return services != null && !services.isEmpty();
        } catch (Exception e) {
            log.warn("[Health] Nacos 检查失败: {}", e.getMessage());
            return false;
        }
    }

    private Mono<Boolean> checkDify() {
        return webClientBuilder.build()
                .post()
                .uri("lb://agent-service-dify-admin/api/app/test-connection")
                .bodyValue(Map.of("endpoint", "", "apiKey", ""))
                .retrieve()
                .bodyToMono(Map.class)
                .map(response -> {
                    Object data = response.get("data");
                    if (data instanceof Map) {
                        return Boolean.TRUE.equals(((Map<?, ?>) data).get("success"));
                    }
                    return Boolean.TRUE.equals(response.get("success"));
                })
                .onErrorResume(e -> {
                    log.warn("[Health] Dify 检查失败: {}", e.getMessage());
                    return Mono.just(false);
                });
    }

    private Map<String, Object> status(boolean ok, String message) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("ok", ok);
        if (message != null) s.put("message", message);
        return s;
    }
}
