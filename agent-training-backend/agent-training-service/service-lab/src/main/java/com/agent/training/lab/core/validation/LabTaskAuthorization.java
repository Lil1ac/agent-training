package com.agent.training.lab.core.validation;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.client.TaskClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import com.agent.training.lab.exam.ExamWorkspace;
import java.util.UUID;
import java.util.stream.Collectors;

/** 在 HTTP 请求线程确认任务可见性，再进入异步运行；不依赖跨线程的用户上下文。 */
@Component
@RequiredArgsConstructor
public class LabTaskAuthorization {
    private final TaskClient tasks;

    public void authorize(UUID taskId) {
        if (taskId == null) throw new BusinessException("bad_request", "taskId 不能为空");
        var exam = ExamWorkspace.current();
        if (exam != null) { exam.require(taskId); return; }
        authorize(List.of(taskId));
    }

    public void authorize(List<UUID> taskIds) {
        if (taskIds == null || taskIds.stream().anyMatch(Objects::isNull)) {
            throw new BusinessException("bad_request", "taskIds 无效");
        }
        if (RequestIdentity.current().isTeacher() || taskIds.isEmpty()) return;
        var published = tasks.getTasksByIds(taskIds).stream()
                .filter(task -> "PUBLISHED".equals(task.getPublishStatus()))
                .map(task -> task.getId()).collect(Collectors.toSet());
        if (!published.containsAll(taskIds)) throw new BusinessException(403, "任务不存在或尚未发布");
    }
}
