package com.agent.training.task.service;

import com.agent.training.common.model.PageResult;
import com.agent.training.task.entity.TaskRepository;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;
import java.util.UUID;

public interface TaskService extends IService<TaskRepository> {
    /**
     * 获取所有任务
     * @return 任务列表
     */
    List<TaskRepository> getAllTasks();

    /**
     * 分页查询任务（按名称关键词模糊搜索）
     * @param page 页码，从 1 开始
     * @param pageSize 每页条数
     * @param keyword 任务名称关键词，为空则不过滤
     * @return 分页结果
     */
    PageResult<TaskRepository> getTaskPage(int page, int pageSize, String keyword);

    /**
     * 根据ID获取任务
     * @param id 任务ID
     * @return 任务信息
     */
    TaskRepository getTaskById(UUID id);

    List<TaskRepository> getTasksByIds(List<UUID> ids);

    boolean canReadRuntimeMetrics(UUID id, UUID teacherId);

    boolean assignRuntimeMonitorTeacher(UUID id, UUID teacherId);

    /**
     * 创建任务
     * @param task 任务信息
     * @return 创建后的任务
     */
    TaskRepository createTask(TaskRepository task);

    /**
     * 更新任务
     * @param id 任务ID
     * @param task 任务信息
     * @return 更新后的任务
     */
    TaskRepository updateTask(UUID id, TaskRepository task);

    /**
     * 删除任务
     * @param id 任务ID
     * @return 是否删除成功
     */
    boolean deleteTask(UUID id);

    /**
     * 按给定顺序更新任务的 sortOrder（用于拖拽排序发布顺序）
     * @param taskIdsInOrder 任务 ID 列表，顺序即为展示顺序
     */
    void updateSortOrder(List<UUID> taskIdsInOrder);

    /**
     * 获取已发布任务列表（不含大字段，供列表展示用）
     * @return 任务列表
     */
    List<TaskRepository> getPublishedTaskList();
}
