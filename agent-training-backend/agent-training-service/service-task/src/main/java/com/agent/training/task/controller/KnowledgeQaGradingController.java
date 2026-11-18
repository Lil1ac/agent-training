package com.agent.training.task.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.task.service.KnowledgeQaGradingService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RequireTeacher
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/task/manage/{id}/knowledge-qa-grading")
public class KnowledgeQaGradingController {
    private final KnowledgeQaGradingService grading;

    @GetMapping
    public ResponseEntity<KnowledgeQaGradingService.Draft> get(@PathVariable("id") UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(grading.getDraft(id));
    }

    @Audited(action = "update_knowledge_qa_grading", targetIdParam = "id", summary = "更新知识问答判题配置")
    @PutMapping
    public ResponseEntity<KnowledgeQaGradingService.Draft> save(@PathVariable("id") UUID id, @RequestBody JsonNode body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(grading.saveDraft(id, body));
    }
}
