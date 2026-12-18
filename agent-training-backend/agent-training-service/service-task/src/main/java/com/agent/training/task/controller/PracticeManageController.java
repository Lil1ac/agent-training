package com.agent.training.task.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.task.service.PracticeTemplates;
import com.agent.training.task.service.PracticeScenarios;
import com.agent.training.task.dto.GenericGradingConfig;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RequireTeacher
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/task/manage/practice")
public class PracticeManageController {
    private final PracticeTemplates templates;

    @PostMapping("/scenarios")
    public List<GenericGradingConfig.Case> scenarios(@RequestBody JsonNode example) {
        return PracticeScenarios.generate(example);
    }

    @GetMapping
    public List<PracticeTemplates.Draft> drafts() {
        return templates.list();
    }

    @GetMapping("/templates")
    public List<PracticeTemplates.Example> catalog() {
        return templates.catalog();
    }

    @GetMapping("/extensions")
    public List<PracticeTemplates.Example> extensions() {
        return templates.extensions();
    }

    @Audited(action = "copy_practice", targetIdParam = "id", summary = "复制题库草稿")
    @PostMapping("/{id}/copy")
    public UUID copy(@PathVariable UUID id, @RequestBody PracticeTemplates.Copy request) {
        return templates.copy(id, request.code(), RequestIdentity.current().self(null));
    }

    @Audited(action = "create_practice", summary = "创建题库草稿")
    @PostMapping
    public UUID create(@RequestBody PracticeTemplates.Create request) {
        return templates.create(request, RequestIdentity.current().self(null));
    }
}
