package com.agent.training.lab.common.progress.service;

import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.task.dto.TaskDTO;

import java.util.List;
import java.util.UUID;

/**
 * 统一学生任务进度服务（标准演练与实验台共用）。
 * 负责进度 CRUD，与任务类型无关。
 */
public interface StudentTaskProgressService {

    /**
     * 获取或创建进度。无则创建：若 task 有 template_graph 则作为初始 graph_data；
     * 若 task 有 standard_step_protocol 则初始化 current_step_index=0、protocol_version。
     * @param mode 'standard' 或 'experiment'
     */
    StudentTaskProgress getOrCreate(UUID userId, UUID taskId, TaskDTO task, String mode);

    StudentTaskProgress get(UUID userId, UUID taskId, String mode);

    /** 在事务内读取并锁定当前进度，用于运行受理与标准演练提交。 */
    StudentTaskProgress getForUpdate(UUID userId, UUID taskId, String mode);

    StudentTaskProgress getById(UUID id);

    List<StudentTaskProgress> list(UUID userId, UUID taskId, String mode);

    List<StudentTaskProgress> listByTaskIds(UUID userId, List<UUID> taskIds, String mode);

    void saveGraph(UUID progressId, String graphData);

    void saveGraph(StudentTaskProgress progress, String graphData);

    void updateCompletedSteps(UUID progressId, String completedSteps);

    void updateStepIndex(UUID progressId, int stepIndex, String protocolVersion);

    void markSubmitted(StudentTaskProgress progress, UUID runId);

    void resetForStandard(UUID userId, UUID taskId, TaskDTO task, String mode);

    boolean removeById(UUID progressId);

    boolean isGraphEmpty(String graphData);

    /**
     * 更新进度状态（NOT_STARTED / IN_PROGRESS / SUBMITTED）。
     */
    void updateStatus(UUID progressId, String status);
}
