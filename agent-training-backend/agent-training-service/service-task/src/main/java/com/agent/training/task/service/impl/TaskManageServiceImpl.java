package com.agent.training.task.service.impl;

import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.service.GenericGradingService;
import com.agent.training.task.service.TaskManageService;
import com.agent.training.task.service.TaskService;
import com.agent.training.task.service.KnowledgeQaGradingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TaskManageServiceImpl implements TaskManageService {

    private final TaskService taskService;
    private final TaskConverter taskConverter;
    private final com.agent.training.task.service.TaskPublicationService publications;
    private final KnowledgeQaGradingService knowledgeGrading;
    private final GenericGradingService genericGrading;

    @Override
    public TaskRepository updateTask(UUID id, TaskDTO taskDTO) {
        TaskRepository entity = taskConverter.toEntity(taskDTO);
        return taskService.updateTask(id, entity);
    }

    @Override
    public TaskRepository publish(UUID id) {
        return publications.publish(id, knowledgeGrading.preparePublication(id), genericGrading.preparePublication(id));
    }

    @Override
    public TaskRepository unpublish(UUID id) {
        return publications.unpublish(id);
    }
}
