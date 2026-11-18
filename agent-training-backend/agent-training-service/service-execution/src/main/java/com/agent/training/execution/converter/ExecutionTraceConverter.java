package com.agent.training.execution.converter;

import com.agent.training.execution.dto.*;
import com.agent.training.execution.entity.*;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Component;

/** 轨迹版本字段与其余契约一起生成映射，避免新增审计字段时漏传。 */
@Component
public class ExecutionTraceConverter {
    public ExecutionTraceDTO toDTO(ExecutionTrace entity) {
        return Mappers.getMapper(com.agent.training.execution.entity.ExecutionTraceToExecutionTraceDTOMapper.class).convert(entity);
    }
    public ExecutionTraceListDTO toListDTO(ExecutionTrace entity) {
        return Mappers.getMapper(com.agent.training.execution.entity.ExecutionTraceToExecutionTraceListDTOMapper.class).convert(entity);
    }
    public ExecutionTrace toEntity(ExecutionTraceDTO dto) {
        return Mappers.getMapper(com.agent.training.execution.dto.ExecutionTraceDTOToExecutionTraceMapper.class).convert(dto);
    }
}
