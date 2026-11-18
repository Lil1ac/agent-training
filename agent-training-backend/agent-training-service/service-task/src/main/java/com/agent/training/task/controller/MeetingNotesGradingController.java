package com.agent.training.task.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.task.dto.MeetingNotesGradingConfig;
import com.agent.training.task.service.MeetingNotesGradingService;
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

/** 题库配置沿用任务管理教师权限，答题接口只读取公开字段。 */
@RequireTeacher
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/task/manage/{id}/grading")
public class MeetingNotesGradingController {
    private final MeetingNotesGradingService grading;

    @GetMapping
    public ResponseEntity<MeetingNotesGradingConfig> get(@PathVariable("id") UUID id) {
        return privateResponse(grading.getDraft(id));
    }

    @Audited(action = "update_meeting_notes_grading", targetIdParam = "id", summary = "更新会议纪要判题")
    @PutMapping
    public ResponseEntity<MeetingNotesGradingConfig> save(@PathVariable("id") UUID id, @RequestBody JsonNode body) {
        return privateResponse(grading.saveDraft(id, body));
    }

    private ResponseEntity<MeetingNotesGradingConfig> privateResponse(MeetingNotesGradingConfig config) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(config);
    }
}
