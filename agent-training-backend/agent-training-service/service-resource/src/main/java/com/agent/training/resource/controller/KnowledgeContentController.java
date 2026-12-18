package com.agent.training.resource.controller;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.resource.knowledge.KnowledgeContentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/knowledge/student/datasets/{datasetId}/documents/{documentId}/content")
@RequiredArgsConstructor
public class KnowledgeContentController {
    private final KnowledgeContentService content;
    @GetMapping
    public KnowledgeContentService.View read(@PathVariable String datasetId, @PathVariable String documentId,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int size) {
        return content.read(RequestIdentity.current().self(null), datasetId, documentId, page, size);
    }
    @PutMapping("/segments/{segmentId}")
    public void edit(@PathVariable String datasetId, @PathVariable String documentId, @PathVariable UUID segmentId,
            @RequestBody KnowledgeContentService.Edit edit) {
        content.edit(RequestIdentity.current().self(null), datasetId, documentId, segmentId, edit);
    }
}
