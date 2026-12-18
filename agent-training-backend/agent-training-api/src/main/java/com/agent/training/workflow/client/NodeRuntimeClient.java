package com.agent.training.workflow.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.model.dto.PlatformModelBinding;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 资源服务只接收经过验证的主体和结构化输入。供应商密钥与网络配置不会进入 Lab。 */
@FeignClient(name = "agent-service-resource", contextId = "nodeRuntimeClient",
        path = "/internal/workflow/nodes", configuration = FeignInnerConfig.class)
public interface NodeRuntimeClient {
    record Message(String role, String content) {}
    record Prompt(UUID actor, PlatformModelBinding model, List<Message> messages, Map<String, Number> parameters) {}
    record Query(UUID actor, UUID dataset, String method, String question, int limit,
                 PlatformModelBinding reranker, String expectedRevision) {}
    record Upload(UUID actor, UUID task, String fileName, byte[] bytes) {
        @Override public String toString() { return "Upload[task=" + task + "]"; }
    }
    record Attachment(UUID actor, UUID task, UUID id) {}
    record Document(UUID actor, UUID dataset, UUID document, String revision) {}
    record Passage(UUID datasetId, UUID documentId, UUID segmentId, String text) {}
    record Completion(String text, Long inputTokens, Long outputTokens) {}
    enum State { OK, BUSY, REJECTED, UNKNOWN }
    record Response<T>(State state, T value) {}

    @PostMapping("/complete")
    Response<Completion> complete(@RequestBody Prompt request);

    @PostMapping("/attachment/upload")
    Response<UUID> upload(@RequestBody Upload request);

    @PostMapping("/attachment/read")
    Response<String> attachment(@RequestBody Attachment request);

    @PostMapping("/document")
    Response<String> document(@RequestBody Document request);

    @PostMapping("/search")
    Response<List<Passage>> search(@RequestBody Query request);
}
