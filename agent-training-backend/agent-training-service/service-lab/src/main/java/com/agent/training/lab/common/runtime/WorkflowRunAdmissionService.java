package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.core.validation.TaskConfigValidator;
import com.agent.training.task.dto.TaskDTO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WorkflowRunAdmissionService {

    private final WorkflowRunStore store;
    private final StudentTaskProgressService progressService;
    private final StandardStepValidator stepValidator;
    private final TaskConfigValidator taskConfigValidator;
    private final ObjectMapper mapper;
    private final WorkflowRunQueueStore queue;

    @Transactional
    public WorkflowRun.Admission admit(UUID userId, UUID taskId, String mode, TaskDTO task,
                                       Map<String, Object> graph, WorkflowRunKey key) {
        return admit(userId,taskId,mode,task,graph,key,null);
    }

    @Transactional
    public WorkflowRun.Admission admit(UUID userId, UUID taskId, String mode, TaskDTO task,
                                       Map<String, Object> graph, WorkflowRunKey key, WorkflowRunQueueStore.Payload payload) {
        var progress = progressService.getForUpdate(userId, taskId, mode);
        if (progress == null) {
            progressService.getOrCreate(userId, taskId, task, mode);
            progress = progressService.getForUpdate(userId, taskId, mode);
        }
        if (progress == null) {
            throw new BusinessException("state_not_found", "未找到进度记录");
        }
        // 在进度行锁内复查，避免两个 Lab 实例接受同一个请求或重发覆盖较新的图。
        var existing = store.findExisting(userId, taskId, mode, key);
        if (existing != null) {
            return new WorkflowRun.Admission(existing, false);
        }
        progress.requireTaskVersion(task);
        taskConfigValidator.validate(task, graph);
        if ("standard".equals(mode) && !stepValidator.canRun(progress, task)) {
            throw new BusinessException("steps_not_completed", "要求先完成标准步骤协议的所有步骤引导");
        }
        try {
            progressService.saveGraph(progress, mapper.writeValueAsString(graph));
        } catch (JsonProcessingException e) {
            throw new BusinessException("bad_graph_data", "图数据序列化失败");
        }
        // 读取 PostgreSQL 触发器生成的版本，保存图和创建运行单同事务提交。
        var saved = progressService.getById(progress.getId());
        // 排队输入与图版本在同一事务冻结，后台领取后不再读取可变的学生草稿。
        return new WorkflowRun.Admission(queue.enabled() && payload!=null
                ? queue.enqueue(saved,key,payload) : store.insert(saved,key), true);
    }
}
