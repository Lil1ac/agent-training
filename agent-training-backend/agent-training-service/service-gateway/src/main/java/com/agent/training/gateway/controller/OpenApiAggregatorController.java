package com.agent.training.gateway.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.*;

/**
 * OpenAPI 文档聚合控制器
 * 从各个微服务收集 OpenAPI 规范并聚合成一份完整的文档
 */
@Slf4j
@RestController
@RequestMapping("/doc")
@RequiredArgsConstructor
@Tag(name = "API文档", description = "OpenAPI聚合文档与 服务状态查询")
public class OpenApiAggregatorController {

    private final DiscoveryClient discoveryClient;
    private final WebClient.Builder webClientBuilder;

    private static final List<ServiceDocConfig> SERVICE_CONFIGS = List.of(
            new ServiceDocConfig("agent-service-user", "用户服务", "User API - 用户管理、认证、SSO登录", "/v3/api-docs"),
            new ServiceDocConfig("agent-service-task", "任务服务", "Task API - 任务管理（教师端）", "/v3/api-docs"),
            new ServiceDocConfig("agent-service-lab", "实训服务", "Lab API - 学生实训Workflow执行", "/v3/api-docs"),
            new ServiceDocConfig("agent-service-execution", "执行服务", "Execution API - 执行追踪与快照", "/v3/api-docs"),
            new ServiceDocConfig("agent-service-dify-admin", "Dify管理服务", "Dify Admin API - Dify应用与知识库管理", "/v3/api-docs")
    );

    @Operation(summary = "聚合OpenAPI JSON文档")
    @GetMapping(value = "/openapi.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Map<String, Object>> getCombinedOpenApi() {
        log.info("[OpenAPI] 开始聚合各服务 OpenAPI 文档");

        List<Mono<Map<String, Object>>> docMonos = SERVICE_CONFIGS.stream()
                .filter(config -> hasService(config.serviceName))
                .map(config -> fetchServiceDoc(config.serviceName, config.path)
                        .map(doc -> {
                            if (doc != null) {
                                doc.put("_serviceName", config.serviceName);
                                doc.put("_serviceTitle", config.serviceTitle);
                                doc.put("_serviceTagDesc", config.tagDesc);
                            }
                            return doc;
                        })
                        .onErrorResume(e -> {
                            log.warn("[OpenAPI] 获取 {} 文档失败: {}", config.serviceName, e.getMessage());
                            return Mono.just(Map.of("_failed", config.serviceName));
                        }))
                .toList();

        return Mono.zip(docMonos, results -> results)
                .map(this::mergeOpenApiDocs);
    }

    @Operation(summary = "聚合OpenAPI YAML文档")
    @GetMapping(value = "/openapi.yaml", produces = "application/yaml")
    public Mono<String> getCombinedOpenApiYaml() {
        return getCombinedOpenApi()
                .map(this::toYaml);
    }

    @Operation(summary = "获取可用服务列表")
    @GetMapping(value = "/services", produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> getAvailableServices() {
        Map<String, Object> result = new HashMap<>();
        List<Map<String, Object>> services = new ArrayList<>();

        for (ServiceDocConfig config : SERVICE_CONFIGS) {
            boolean available = hasService(config.serviceName);
            List<ServiceInstance> instances = available
                    ? discoveryClient.getInstances(config.serviceName)
                    : List.of();

            Map<String, Object> svc = new LinkedHashMap<>();
            svc.put("name", config.serviceName);
            svc.put("title", config.serviceTitle);
            svc.put("description", config.tagDesc);
            svc.put("available", available);
            svc.put("port", available && !instances.isEmpty() ? instances.get(0).getPort() : null);
            svc.put("docUrl", available ? "http://" + instances.get(0).getUri().getHost() + ":" + instances.get(0).getPort() + config.path : null);
            services.add(svc);
        }

        result.put("services", services);
        result.put("aggregatedDocUrl", "http://localhost:8080/doc/openapi.json");
        return result;
    }

    private boolean hasService(String serviceName) {
        return !discoveryClient.getInstances(serviceName).isEmpty();
    }

    private Mono<Map<String, Object>> fetchServiceDoc(String serviceName, String apiDocsPath) {
        List<ServiceInstance> instances = discoveryClient.getInstances(serviceName);
        if (instances.isEmpty()) {
            return Mono.just(Map.of("error", "Service not found: " + serviceName));
        }

        String baseUrl = instances.get(0).getUri().toString();
        String docUrl = baseUrl + apiDocsPath;

        log.debug("[OpenAPI] 获取 {} 文档 from {}", serviceName, docUrl);

        return webClientBuilder.build()
                .get()
                .uri(docUrl)
                .retrieve()
                .bodyToMono(Map.class)
                .map(obj -> (Map<String, Object>) obj);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> mergeOpenApiDocs(Object[] results) {
        Map<String, Object> combined = new LinkedHashMap<>();
        combined.put("openapi", "3.0.3");
        combined.put("info", createInfo());
        combined.put("servers", createServers());
        combined.put("tags", createTags());
        combined.put("paths", new LinkedHashMap<>());
        combined.put("components", createComponents());
        combined.put("security", List.of(Map.of("BearerAuth", List.of())));

        Map<String, Object> paths = (Map<String, Object>) combined.get("paths");
        Map<String, Object> components = (Map<String, Object>) combined.get("components");
        Map<String, Object> schemas = (Map<String, Object>) components.computeIfAbsent("schemas", k -> new LinkedHashMap<>());

        for (Object result : results) {
            if (result instanceof Map) {
                Map<String, Object> doc = (Map<String, Object>) result;

                if (doc.containsKey("_failed")) {
                    log.warn("[OpenAPI] 跳过失败服务: {}", doc.get("_failed"));
                    continue;
                }

                String serviceName = (String) doc.getOrDefault("_serviceName", "unknown");
                String serviceTagDesc = (String) doc.getOrDefault("_serviceTagDesc", serviceName);

                // 合并 paths，为每个路径添加 tag
                if (doc.containsKey("paths")) {
                    Map<String, Object> docPaths = (Map<String, Object>) doc.get("paths");
                    docPaths.forEach((path, pathItem) -> {
                        // 为 path 下每个 HTTP 方法添加 tag
                        if (pathItem instanceof Map) {
                            Map<String, Object> pathItemMap = (Map<String, Object>) pathItem;
                            pathItemMap.forEach((method, operation) -> {
                                if (operation instanceof Map) {
                                    Map<String, Object> operationMap = (Map<String, Object>) operation;
                                    // 添加或更新 tags
                                    List<String> operationTags = (List<String>) operationMap.computeIfAbsent("tags", k -> new ArrayList<>());
                                    if (!operationTags.contains(serviceName)) {
                                        operationTags.add(0, serviceName); // 服务 tag 放在最前面
                                    }
                                    // 添加 BearerAuth security
                                    List<List<String>> security = (List<List<String>>) operationMap.computeIfAbsent("security", k -> new ArrayList<>());
                                    if (security.isEmpty()) {
                                        security.add(List.of("BearerAuth"));
                                    }
                                }
                            });
                        }
                        paths.put(path, pathItem);
                    });
                }

                // 合并 schemas
                if (doc.containsKey("components")) {
                    Map<String, Object> docComponents = (Map<String, Object>) doc.get("components");
                    if (docComponents.containsKey("schemas")) {
                        Map<String, Object> docSchemas = (Map<String, Object>) docComponents.get("schemas");
                        docSchemas.forEach((name, schema) -> {
                            schemas.put(serviceName + "_" + name, schema);
                        });
                    }
                }

                log.info("[OpenAPI] 合并 {} 完成, 共 {} paths",
                        serviceName,
                        doc.containsKey("paths") ? ((Map<?, ?>) doc.get("paths")).size() : 0);
            }
        }

        return combined;
    }

    private Map<String, Object> createInfo() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("title", "Agent Training Platform API");
        info.put("description", """
            Agent 实训平台 API 聚合文档

            ## 服务模块
            - **用户服务 (agent-service-user)**: 用户管理、登录认证、SSO
            - **任务服务 (agent-service-task)**: 教师端任务管理
            - **实训服务 (agent-service-lab)**: 学生实验Workflow执行
            - **执行服务 (agent-service-execution)**: 执行追踪与快照
            - **Dify管理服务 (agent-service-dify-admin)**: Dify应用与知识库管理

            ## 认证方式
            所有需认证接口请在请求头携带:
            ```
            Authorization: Bearer <accessToken>
            ```

            获取 Token: `POST /api/users/login`
            刷新 Token: `POST /api/auth/refresh`
            """);
        info.put("version", "1.0.0");
        info.put("contact", Map.of(
                "name", "Agent Training Platform",
                "email", "support@agent-training.com"
        ));
        info.put("license", Map.of(
                "name", "MIT",
                "url", "https://opensource.org/licenses/MIT"
        ));
        return info;
    }

    private List<Map<String, Object>> createTags() {
        List<Map<String, Object>> tags = new ArrayList<>();
        for (ServiceDocConfig config : SERVICE_CONFIGS) {
            Map<String, Object> tag = new LinkedHashMap<>();
            tag.put("name", config.serviceName);
            tag.put("description", config.tagDesc);
            tags.add(tag);
        }
        return tags;
    }

    private List<Map<String, Object>> createServers() {
        return List.of(
                Map.of("url", "http://localhost:8080", "description", "API Gateway"),
                Map.of("url", "http://localhost:8086", "description", "用户服务"),
                Map.of("url", "http://localhost:8081", "description", "任务服务"),
                Map.of("url", "http://localhost:8084", "description", "实训服务"),
                Map.of("url", "http://localhost:8083", "description", "执行服务"),
                Map.of("url", "http://localhost:8088", "description", "Dify管理服务")
        );
    }

    private Map<String, Object> createComponents() {
        Map<String, Object> components = new LinkedHashMap<>();

        // Schemas
        Map<String, Object> schemas = new LinkedHashMap<>();
        schemas.put("ErrorResponse", Map.of(
                "type", "object",
                "properties", Map.of(
                        "code", Map.of("type", "string", "description", "错误码"),
                        "message", Map.of("type", "string", "description", "错误信息")
                )
        ));
        schemas.put("PageResult", Map.of(
                "type", "object",
                "properties", Map.of(
                        "items", Map.of("type", "array", "items", Map.of("$ref", "#/components/schemas/Object")),
                        "total", Map.of("type", "integer"),
                        "page", Map.of("type", "integer"),
                        "pageSize", Map.of("type", "integer")
                )
        ));
        components.put("schemas", schemas);

        // Security Schemes
        components.put("securitySchemes", Map.of(
                "BearerAuth", Map.of(
                        "type", "http",
                        "scheme", "bearer",
                        "bearerFormat", "JWT",
                        "description", "JWT access token. 获取方式: POST /api/users/login"
                )
        ));

        return components;
    }

    private String toYaml(Map<String, Object> doc) {
        StringBuilder sb = new StringBuilder();
        sb.append("openapi: \"3.0.3\"\n");
        sb.append("info:\n");
        sb.append("  title: \"").append(doc.get("title")).append("\"\n");

        Object desc = doc.get("description");
        if (desc != null) {
            sb.append("  description: |\n");
            for (String line : desc.toString().split("\n")) {
                sb.append("    ").append(line).append("\n");
            }
        }
        sb.append("  version: \"").append(doc.get("version")).append("\"\n");
        sb.append("servers:\n");
        sb.append("  - url: http://localhost:8080\n");
        sb.append("    description: API Gateway\n");
        sb.append("tags:\n");
        sb.append("  - name: agent-service-user\n");
        sb.append("    description: 用户服务 API\n");
        sb.append("  - name: agent-service-task\n");
        sb.append("    description: 任务服务 API\n");
        return sb.toString();
    }

    private record ServiceDocConfig(String serviceName, String serviceTitle, String tagDesc, String path) {}
}
