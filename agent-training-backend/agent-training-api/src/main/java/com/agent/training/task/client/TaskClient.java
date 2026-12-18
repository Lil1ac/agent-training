package com.agent.training.task.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.GenericGradingPreview;
import com.agent.training.task.dto.KnowledgeQaGradingConfig;
import com.agent.training.task.dto.MeetingNotesGradingConfig;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskListDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@FeignClient(name = "agent-service-task", contextId = "taskClient", path = "/internal/tasks", configuration = FeignInnerConfig.class)
public interface TaskClient {

    /** 教师统计需要全部未删除任务，不能复用学生的已发布任务列表。 */
    @GetMapping("/summaries")
    List<TaskListDTO> getTaskSummaries();

    /** 排行榜只采纳当前已上架的题目版本，由 Task 确认可见性。 */
    @GetMapping("/practice-versions")
    List<UUID> getPracticeVersions();

    @GetMapping("/{id}")
    TaskDTO getTaskById(@PathVariable("id") UUID id);

    /** 仅供 Lab 服务核验实时监控授权。teacherId 省略表示已验证的管理员。 */
    @GetMapping("/{id}/runtime-metrics-access")
    boolean canReadRuntimeMetrics(@PathVariable("id") UUID id,
                                  @RequestParam(value = "teacherId", required = false) UUID teacherId);

    @GetMapping("/{id}/versions/{versionId}")
    TaskDTO getTaskVersion(@PathVariable("id") UUID id, @PathVariable("versionId") UUID versionId);

    @GetMapping("/{id}/versions/{versionId}/grading")
    MeetingNotesGradingConfig getMeetingNotesGrading(@PathVariable("id") UUID id,
                                                     @PathVariable("versionId") UUID versionId);

    @GetMapping("/{id}/versions/{versionId}/knowledge-qa-grading")
    KnowledgeQaGradingConfig getKnowledgeQaGrading(@PathVariable("id") UUID id,
                                                   @PathVariable("versionId") UUID versionId);

    @GetMapping("/{id}/versions/{versionId}/generic-grading")
    GenericGradingConfig getGenericGrading(@PathVariable("id") UUID id, @PathVariable("versionId") UUID versionId);

    @PostMapping("/{id}/generic-grading/preview")
    GenericGradingPreview prepareGenericGradingPreview(@PathVariable("id") UUID id,
                                                       @RequestBody GenericGradingPreview.Request request);

    @PostMapping("/{id}/generic-grading/complete")
    void completePracticeTrial(@PathVariable("id") UUID id, @RequestBody GenericGradingPreview.Completion completion);

    @PostMapping("/batch")
    List<TaskDTO> getTasksByIds(@RequestBody List<UUID> ids);

}
