package com.agent.training.task.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.mapper.TaskRepositoryMapper;
import com.agent.training.task.service.TaskService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class TaskServiceImpl extends ServiceImpl<TaskRepositoryMapper, TaskRepository> implements TaskService {
    @Override
    public List<TaskRepository> getAllTasks() {
        log.info("获取所有任务");
        return list(new LambdaQueryWrapper<TaskRepository>()
                .orderByAsc(TaskRepository::getSortOrder)
                .orderByAsc(TaskRepository::getId));
    }

    @Override
    public PageResult<TaskRepository> getTaskPage(int page, int pageSize, String keyword) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(pageSize, 100));
        LambdaQueryWrapper<TaskRepository> q = new LambdaQueryWrapper<TaskRepository>()
                .orderByAsc(TaskRepository::getSortOrder)
                .orderByAsc(TaskRepository::getId);
        if (StringUtils.hasText(keyword)) {
            q.like(TaskRepository::getName, keyword.trim());
        }
        Page<TaskRepository> pageParam = new Page<>(safePage, safeSize);
        Page<TaskRepository> result = page(pageParam, q);
        return new PageResult<>(result.getRecords(), result.getTotal(), (int) result.getCurrent(), (int) result.getSize());
    }

    @Override
    public TaskRepository getTaskById(UUID id) {
        log.info("根据ID获取任务: id={}", id);
        return getById(id);
    }

    @Override
    public List<TaskRepository> getTasksByIds(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return listByIds(ids);
    }

    @Override
    public boolean canReadRuntimeMetrics(UUID id, UUID teacherId) {
        // 轮询只查授权，避免读取任务图。逻辑删除由任务 Mapper 处理。
        return lambdaQuery().eq(TaskRepository::getId, id)
                .eq(teacherId != null, TaskRepository::getRuntimeMonitorTeacherId, teacherId).exists();
    }

    @Override
    public boolean assignRuntimeMonitorTeacher(UUID id, UUID teacherId) {
        return lambdaUpdate().eq(TaskRepository::getId, id)
                .set(TaskRepository::getRuntimeMonitorTeacherId, teacherId).update();
    }

    @Override
    public TaskRepository createTask(TaskRepository task) {
        validateMode(task.getWorkflowMode());
        log.info("创建任务: name={}", task.getName());
        task.setPublishStatus("DRAFT");
        task.setPublishedAt(null);
        task.setPublishedVersionId(null);
        save(task);
        return task;
    }

    @Override
    public TaskRepository updateTask(UUID id, TaskRepository task) {
        // 修改草稿允许只提交变更字段。显式填写模式时应在写库前报出可读错误。
        if (task.getWorkflowMode() != null) validateMode(task.getWorkflowMode());
        log.info("更新任务草稿: id={}", id);
        task.setPublishStatus(null);
        task.setPublishedAt(null);
        task.setPublishedVersionId(null);
        task.setId(id);
        updateById(task);
        return getById(id);
    }

    private static void validateMode(String mode) {
        if (!"workflow".equals(mode) && !"chat".equals(mode)) {
            throw new BusinessException("bad_request", "该工作流模式不受支持");
        }
    }
    @Override
    public boolean deleteTask(UUID id) {
        log.info("删除任务: id={}", id);
        return removeById(id);
    }

    @Override
    public void updateSortOrder(List<UUID> taskIdsInOrder) {
        if (taskIdsInOrder == null || taskIdsInOrder.isEmpty()) {
            return;
        }
        List<UUID> distinctIds = new ArrayList<>(new LinkedHashSet<>(taskIdsInOrder));
        List<TaskRepositoryMapper.SortOrderUpdate> updates = new ArrayList<>(distinctIds.size());
        for (int i = 0; i < distinctIds.size(); i++) {
            updates.add(new TaskRepositoryMapper.SortOrderUpdate(distinctIds.get(i), i));
        }
        log.info("更新任务展示顺序: 共 {} 个", updates.size());
        baseMapper.batchUpdateSortOrder(updates);
    }

    @Override
    public List<TaskRepository> getPublishedTaskList() {
        return list(new LambdaQueryWrapper<TaskRepository>()
                .select(TaskRepository.class, c -> {
                    String property = c.getProperty();
                    return !"description".equals(property) &&
                            !"referenceGraph".equals(property) &&
                            !"templateGraph".equals(property) &&
                            !"testCases".equals(property) &&
                            !"standardStepProtocol".equals(property);
                })
                .eq(TaskRepository::getPublishStatus, "PUBLISHED")
                .orderByAsc(TaskRepository::getSortOrder)
                .orderByAsc(TaskRepository::getId));
    }
}
