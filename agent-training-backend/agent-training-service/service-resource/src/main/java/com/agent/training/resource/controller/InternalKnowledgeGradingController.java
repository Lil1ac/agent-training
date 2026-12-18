package com.agent.training.resource.controller;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.resource.knowledge.KnowledgeGradingCorpus;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/internal/knowledge/datasets")
@RequiredArgsConstructor
public class InternalKnowledgeGradingController {
    private final KnowledgeGradingCorpus corpus;

    @GetMapping("/{id}/practice-source")
    public com.agent.training.resource.client.KnowledgeAccessClient.PracticeSource practiceSource(@PathVariable("id") UUID id) {
        if (!"agent-service-task".equals(RequestIdentity.current().serviceName())) {
            throw new BusinessException(403, "仅允许 Task 读取出题资料");
        }
        return corpus.practiceSource(id);
    }

    @GetMapping("/{id}/workflow-revision")
    public String workflowRevision(@PathVariable("id") UUID id,
            @org.springframework.web.bind.annotation.RequestParam("actor") UUID actor) {
        requireLab();
        return corpus.readableRevision(id, actor);
    }

    @GetMapping("/{id}/documents/{document}/workflow-revision")
    public ApiResponse<String> documentRevision(@PathVariable("id") UUID id,
            @PathVariable("document") UUID document, @org.springframework.web.bind.annotation.RequestParam("actor") UUID actor) {
        requireLab();
        return ApiResponse.success(corpus.documentRevision(id, document, actor));
    }

    private static void requireLab() {
        if (!"agent-service-lab".equals(RequestIdentity.current().serviceName())) {
            throw new BusinessException(403, "仅允许 Lab 读取工作流资料版本");
        }
    }

    @GetMapping("/{id}/grading-revision")
    public String gradingRevision(@PathVariable("id") UUID id) {
        String service = RequestIdentity.current().serviceName();
        if (!"agent-service-task".equals(service) && !"agent-service-lab".equals(service)) {
            throw new BusinessException(403, "仅允许 Task 或 Lab 读取判题资料版本");
        }
        return corpus.revision(id);
    }
}
