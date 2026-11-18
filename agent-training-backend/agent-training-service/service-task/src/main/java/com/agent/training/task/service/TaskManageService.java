package com.agent.training.task.service;

import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.model.FromAppTaskRequest;

import java.util.UUID;

public interface TaskManageService {

    TaskRepository createOrGetDraftByApp(FromAppTaskRequest request, UUID teacherId);

    TaskRepository updateTask(UUID id, TaskDTO taskDTO);

    TaskRepository pullAnswer(UUID id);

    TaskRepository publish(UUID id);

    TaskRepository unpublish(UUID id);
}
