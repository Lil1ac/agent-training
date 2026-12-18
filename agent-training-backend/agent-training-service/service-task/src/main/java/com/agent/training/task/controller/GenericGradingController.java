package com.agent.training.task.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.task.service.GenericGradingDraft;
import com.agent.training.task.service.GenericGradingService;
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
@RequestMapping("/api/task/manage/{id}/generic-grading")
public class GenericGradingController {
    private final GenericGradingService grading;

    @GetMapping
    public ResponseEntity<GenericGradingDraft> get(@PathVariable("id") UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(grading.getDraft(id));
    }

    @GetMapping("/verification")
    public ResponseEntity<GenericGradingService.Verification> verification(@PathVariable("id") UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(grading.verification(id));
    }

    @Audited(action = "update_generic_grading", targetIdParam = "id", summary = "更新通用判题")
    @PutMapping
    public ResponseEntity<GenericGradingDraft> save(@PathVariable("id") UUID id, @RequestBody JsonNode body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(grading.saveDraft(id, body));
    }
}
