package com.agent.training.task.converter;

import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskListDTO;
import com.agent.training.task.dto.TaskVO;
import com.agent.training.task.entity.TaskRepository;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Component;

/** JSON 规则集中在 TaskJsonMapping，字段映射由 MapStruct-Plus 生成。 */
@Component
public class TaskConverter {
    private final com.agent.training.task.entity.TaskRepositoryToTaskDTOMapper tasks =
            Mappers.getMapper(com.agent.training.task.entity.TaskRepositoryToTaskDTOMapper.class);
    private final com.agent.training.task.dto.TaskDTOToTaskRepositoryMapper drafts =
            Mappers.getMapper(com.agent.training.task.dto.TaskDTOToTaskRepositoryMapper.class);
    private final com.agent.training.task.dto.TaskDTOToTaskVOMapper views =
            Mappers.getMapper(com.agent.training.task.dto.TaskDTOToTaskVOMapper.class);
    private final com.agent.training.task.dto.TaskVOToTaskListDTOMapper summaries =
            Mappers.getMapper(com.agent.training.task.dto.TaskVOToTaskListDTOMapper.class);

    public TaskDTO toDTO(TaskRepository entity) { return tasks.convert(entity); }
    public TaskRepository toEntity(TaskDTO dto) { return drafts.convert(dto); }
    public TaskVO toVO(TaskRepository entity) { return views.convert(toDTO(entity)); }
    public TaskListDTO toListDTO(TaskRepository entity) {
        return Mappers.getMapper(com.agent.training.task.entity.TaskRepositoryToTaskListDTOMapper.class).convert(entity);
    }
    public TaskListDTO toListDTO(TaskDTO dto) { return summaries.convert(views.convert(dto)); }
}
