package com.agent.training.dify.controller;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.knowledge.KnowledgeGradingCorpus;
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

    @GetMapping("/{id}/grading-revision")
    public String gradingRevision(@PathVariable("id") UUID id) {
        String service = RequestIdentity.current().serviceName();
        if (!"agent-service-task".equals(service) && !"agent-service-lab".equals(service)) {
            throw new BusinessException(403, "仅允许 Task 或 Lab 读取判题资料版本");
        }
        return corpus.revision(id);
    }
}
