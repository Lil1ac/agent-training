package com.agent.training.task.service;

import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;

import java.util.UUID;

public interface TaskManageService {

    TaskRepository updateTask(UUID id, TaskDTO taskDTO);

    TaskRepository publish(UUID id);

    TaskRepository unpublish(UUID id);
}
