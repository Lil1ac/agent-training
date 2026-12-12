package com.agent.training.lab.exam;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.TaskDTO;

import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;
import java.util.function.Supplier;

/** 仅由已鉴权的考试路由建立。跨 Reactor 调度时显式传递，工作线程退出即清除。 */
public record ExamWorkspace(UUID examId, UUID studentId, TaskDTO task) {
    static final String ATTRIBUTE = ExamWorkspace.class.getName();
    private static final ThreadLocal<ExamWorkspace> ASYNC = new ThreadLocal<>();

    public static ExamWorkspace current() {
        if (ASYNC.get() != null) return ASYNC.get();
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a)
            return (ExamWorkspace) a.getRequest().getAttribute(ATTRIBUTE);
        return null;
    }

    public static UUID id() {
        var w = current();
        return w == null ? null : w.examId;
    }

    public static TaskDTO resolve(UUID taskId, Supplier<TaskDTO> ordinary) {
        var w = current();
        if (w == null) return ordinary.get();
        w.require(taskId);
        return w.task;
    }

    public void require(UUID taskId) {
        if (!task.getId().equals(taskId)) throw new BusinessException(403, "答题上下文与试题不一致");
    }

    public static <T> T call(ExamWorkspace work, Supplier<T> op) {
        if (work == null) return op.get();
        var previous = ASYNC.get();
        ASYNC.set(work);
        try {
            return op.get();
        } finally {
            if (previous == null) ASYNC.remove();
            else ASYNC.set(previous);
        }
    }
}
