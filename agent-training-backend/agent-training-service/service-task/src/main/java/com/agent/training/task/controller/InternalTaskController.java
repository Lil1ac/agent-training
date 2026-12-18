package com.agent.training.task.controller;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.GenericGradingPreview;
import com.agent.training.task.dto.MeetingNotesGradingConfig;
import com.agent.training.task.dto.KnowledgeQaGradingConfig;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskListDTO;
import com.agent.training.task.service.MeetingNotesGradingService;
import com.agent.training.task.service.GenericGradingService;
import com.agent.training.task.service.KnowledgeQaGradingService;
import com.agent.training.task.service.TaskPublicationService;
import com.agent.training.task.service.TaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** 内部只读契约；由统一拦截器验证服务令牌，不向学生暴露草稿任务。 */
@RestController
@RequestMapping("/internal/tasks")
@RequiredArgsConstructor
public class InternalTaskController implements TaskClient {
    private final TaskService taskService;
    private final TaskConverter converter;
    private final TaskPublicationService publications;
    private final MeetingNotesGradingService grading;
    private final KnowledgeQaGradingService knowledgeGrading;
    private final GenericGradingService genericGrading;

    @Override
    @GetMapping("/summaries")
    public List<TaskListDTO> getTaskSummaries() {
        return taskService.getAllTasks().stream().map(converter::toListDTO).toList();
    }

    @Override
    @GetMapping("/practice-versions")
    public List<UUID> getPracticeVersions() {
        return publications.practiceVersions();
    }

    @Override
    @GetMapping("/{id}")
    public TaskDTO getTaskById(@PathVariable("id") UUID id) {
        var task = taskService.getTaskById(id);
        if (task == null) throw new BusinessException("task_not_found", "任务不存在");
        return publications.effective(task);
    }

    @Override
    @GetMapping("/{id}/runtime-metrics-access")
    public boolean canReadRuntimeMetrics(@PathVariable("id") UUID id,
                                         @RequestParam(value = "teacherId", required = false) UUID teacherId) {
        if (!"agent-service-lab".equals(RequestIdentity.current().serviceName())) {
            throw new BusinessException(403, "需要 Lab 服务身份读取实时监控授权");
        }
        return taskService.canReadRuntimeMetrics(id, teacherId);
    }

    @Override
    @GetMapping("/{id}/versions/{versionId}")
    public TaskDTO getTaskVersion(@PathVariable("id") UUID id, @PathVariable("versionId") UUID versionId) {
        return publications.getVersion(id, versionId);
    }

    @Override
    @GetMapping("/{id}/versions/{versionId}/grading")
    public MeetingNotesGradingConfig getMeetingNotesGrading(@PathVariable("id") UUID id,
                                                            @PathVariable("versionId") UUID versionId) {
        requireLabService();
        return grading.getVersion(id, versionId);
    }

    @Override
    @GetMapping("/{id}/versions/{versionId}/knowledge-qa-grading")
    public KnowledgeQaGradingConfig getKnowledgeQaGrading(@PathVariable("id") UUID id,
                                                          @PathVariable("versionId") UUID versionId) {
        requireLabService();
        return knowledgeGrading.getVersion(id, versionId);
    }

    @Override
    @GetMapping("/{id}/versions/{versionId}/generic-grading")
    public GenericGradingConfig getGenericGrading(@PathVariable("id") UUID id,
                                                  @PathVariable("versionId") UUID versionId) {
        requireLabService();
        return genericGrading.getVersion(id, versionId);
    }

    @Override
    @PostMapping("/{id}/generic-grading/preview")
    public GenericGradingPreview prepareGenericGradingPreview(@PathVariable("id") UUID id,
                                                              @RequestBody GenericGradingPreview.Request request) {
        requireLabService();
        return genericGrading.preparePreview(id, request);
    }

    @PostMapping("/{id}/generic-grading/complete")
    public void completePracticeTrial(@PathVariable("id") UUID id, @RequestBody GenericGradingPreview.Completion completion) {
        requireLabService();
        genericGrading.completeTrial(id, completion);
    }

    private static void requireLabService() {
        if (!"agent-service-lab".equals(RequestIdentity.current().serviceName())) {
            throw new BusinessException(403, "需要 Lab 服务身份读取判题用例");
        }
    }

    @Override
    @PostMapping("/batch")
    public List<TaskDTO> getTasksByIds(@RequestBody List<UUID> ids) {
        return publications.effective(taskService.getTasksByIds(ids), false);
    }
}
