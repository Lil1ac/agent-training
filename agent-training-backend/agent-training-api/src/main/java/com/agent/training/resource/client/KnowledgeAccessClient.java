package com.agent.training.resource.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.resource.dto.KnowledgeAccessRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.UUID;

@FeignClient(name = "agent-service-resource", contextId = "knowledgeAccessClient", configuration = FeignInnerConfig.class)
public interface KnowledgeAccessClient {
    @PostMapping("/internal/knowledge/authorize")
    // Feign 对 void 返回值会跳过解码，必须消费业务响应以识别“重建中”等拒绝。
    ApiResponse<Boolean> authorize(@RequestBody KnowledgeAccessRequest request);

    @GetMapping("/internal/knowledge/datasets/{id}/workflow-revision")
    String getWorkflowRevision(@PathVariable("id") UUID id,
            @org.springframework.web.bind.annotation.RequestParam("actor") UUID actor);

    @GetMapping("/internal/knowledge/datasets/{id}/documents/{document}/workflow-revision")
    ApiResponse<String> getWorkflowDocumentRevision(@PathVariable("id") UUID id,
            @PathVariable("document") UUID document, @org.springframework.web.bind.annotation.RequestParam("actor") UUID actor);

    @GetMapping("/internal/knowledge/datasets/{id}/grading-revision")
    String getGradingCorpusRevision(@PathVariable("id") UUID id);

    record PracticeSource(String revision, java.util.List<String> passages) {}

    @GetMapping("/internal/knowledge/datasets/{id}/practice-source")
    PracticeSource practiceSource(@PathVariable("id") UUID id);
}
