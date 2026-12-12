package com.agent.training.task.controller;

import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.agent.training.task.dto.ExamDefinition;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.service.*;

import lombok.RequiredArgsConstructor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class ExamController {
    private final ExamPublicationService exams;
    private final TaskPublicationService publications;
    private final JdbcTemplate db;

    @RequireTeacher
    @PostMapping("/api/task/tests")
    public UUID publish(@RequestBody ExamPublicationService.Publish test) {
        return exams.publish(RequestIdentity.current().self(null), test);
    }

    @RequireTeacher
    @PostMapping("/api/task/exams")
    public void retiredPublish() {
        // 旧客户端带有指定名单，不允许一次旧请求把原本受限的内容发布到公共目录。
        throw new BusinessException(410, "旧考试已停止发布，请从公开测试入口重新选题");
    }

    @GetMapping("/api/task/tests")
    public PageResult<ExamDefinition.TestSummary> catalog(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "24") int size) {
        return exams.catalog(RequestIdentity.current(), false, page, size);
    }

    @RequireTeacher
    @GetMapping("/api/task/tests/managed")
    public PageResult<ExamDefinition.TestSummary> managed(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "24") int size) {
        return exams.catalog(RequestIdentity.current(), true, page, size);
    }

    @GetMapping("/api/task/exams")
    public List<ExamDefinition.Summary> list() {
        return exams.list(RequestIdentity.current());
    }

    public record Choice(UUID id, String name) {}

    @RequireTeacher
    @GetMapping({"/api/task/tests/questions", "/api/task/exams/questions"})
    public List<Choice> choices() {
        return db.query(
                """
                SELECT t.id,v.snapshot->>'name' FROM task_repository t
                JOIN task_publication v ON v.id=t.published_version_id
                WHERE t.deleted=0 AND t.publish_status='PUBLISHED' AND v.generic_grading->>'enabled'='true'
                ORDER BY 2,t.id
                """,
                (r, n) -> new Choice(r.getObject(1, UUID.class), r.getString(2)));
    }

    @GetMapping("/internal/exams/{id}")
    public ExamDefinition definition(@PathVariable UUID id) {
        if (!"agent-service-lab".equals(RequestIdentity.current().serviceName()))
            throw new BusinessException(403, "需要 Lab 服务身份");
        return exams.definition(id);
    }

    @GetMapping({
        "/api/task/tests/{id}/questions/{taskId}",
        "/api/task/exams/{id}/questions/{taskId}"
    })
    public TaskDTO question(@PathVariable UUID id, @PathVariable UUID taskId) {
        var versions =
                db.query(
                        """
                SELECT q.version_id FROM task_exam_question q JOIN task_exam e ON e.id=q.exam_id
                WHERE e.id=? AND q.task_id=? AND (e.public_test OR (CURRENT_TIMESTAMP >= e.starts_at AND
                EXISTS (SELECT 1 FROM task_exam_candidate c WHERE c.exam_id=e.id AND c.student_id=?)))
                """,
                        (r, n) -> r.getObject(1, UUID.class),
                        id,
                        taskId,
                        RequestIdentity.current().self(null));
        if (versions.isEmpty()) throw new BusinessException(403, "无权访问该题目");
        return StudentSnapshotCache.studentView(publications.getVersion(taskId, versions.get(0)));
    }
}
