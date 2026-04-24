package com.agent.training.task.converter;

import com.agent.training.task.dto.TestCaseDTO;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskListDTO;
import com.agent.training.task.dto.TaskVO;
import com.agent.training.task.entity.TaskRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
@Slf4j
public class TaskConverter {
    private final ObjectMapper objectMapper;

    private static List<String> tagsFromString(String s) {
        if (s == null || s.isBlank()) return Collections.emptyList();
        return Stream.of(s.split(",")).map(String::trim).filter(t -> !t.isEmpty()).collect(Collectors.toList());
    }

    private static String tagsToString(List<String> tags) {
        if (tags == null || tags.isEmpty()) return null;
        return String.join(",", tags.stream().map(String::trim).filter(t -> !t.isEmpty()).toList());
    }

    public TaskDTO toDTO(TaskRepository entity) {
        if (entity == null) return null;
        TaskDTO dto = new TaskDTO();
        dto.setId(entity.getId());
        dto.setName(entity.getName());
        dto.setDescription(entity.getDescription());
        dto.setDifyAppId(entity.getDifyAppId());
        dto.setDifyApiKey(entity.getDifyApiKey());
        dto.setTaskType(entity.getTaskType());
        dto.setDifficulty(entity.getDifficulty());
        dto.setTags(tagsFromString(entity.getTags()));
        dto.setSortOrder(entity.getSortOrder() != null ? entity.getSortOrder() : 0);
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        dto.setPublishStatus(entity.getPublishStatus());
        dto.setPublishedAt(entity.getPublishedAt());
        dto.setDifyAppName(entity.getDifyAppName());
        dto.setDifyAppMode(entity.getDifyAppMode());
        dto.setDifyGraphUpdatedAt(entity.getDifyGraphUpdatedAt());

        try {
            if (entity.getDifyGraph() != null) {
                dto.setDifyGraph(objectMapper.readValue(entity.getDifyGraph(), Map.class));
            }
            if (entity.getTemplateGraph() != null) {
                dto.setTemplateGraph(objectMapper.readValue(entity.getTemplateGraph(), Map.class));
            }
            if (entity.getStandardStepProtocol() != null) {
                dto.setStandardStepProtocol(objectMapper.readValue(entity.getStandardStepProtocol(), Object.class));
            }
            if (entity.getTestCases() != null && !entity.getTestCases().isBlank()) {
                dto.setTestCases(objectMapper.readValue(entity.getTestCases(), new TypeReference<List<TestCaseDTO>>() {}));
            }
        } catch (Exception e) {
            log.error("将实体 JSON 字段转换为 DTO 时出错", e);
        }

        return dto;
    }

    public TaskRepository toEntity(TaskDTO dto) {
        if (dto == null) return null;
        TaskRepository entity = new TaskRepository();
        entity.setId(dto.getId());
        entity.setName(dto.getName());
        entity.setDescription(dto.getDescription());
        entity.setDifyAppId(dto.getDifyAppId());
        entity.setDifyApiKey(dto.getDifyApiKey());
        entity.setTaskType(dto.getTaskType());
        entity.setDifficulty(dto.getDifficulty());
        entity.setTags(tagsToString(dto.getTags()));
        entity.setSortOrder(dto.getSortOrder() != null ? dto.getSortOrder() : 0);
        entity.setPublishStatus(dto.getPublishStatus());
        entity.setPublishedAt(dto.getPublishedAt());
        entity.setDifyAppName(dto.getDifyAppName());
        entity.setDifyAppMode(dto.getDifyAppMode());
        entity.setDifyGraphUpdatedAt(dto.getDifyGraphUpdatedAt());

        try {
            if (dto.getDifyGraph() != null) {
                entity.setDifyGraph(objectMapper.writeValueAsString(dto.getDifyGraph()));
            }
            if (dto.getTemplateGraph() != null) {
                entity.setTemplateGraph(objectMapper.writeValueAsString(dto.getTemplateGraph()));
            }
            if (dto.getStandardStepProtocol() != null) {
                entity.setStandardStepProtocol(objectMapper.writeValueAsString(dto.getStandardStepProtocol()));
            }
            if (dto.getTestCases() != null && !dto.getTestCases().isEmpty()) {
                entity.setTestCases(objectMapper.writeValueAsString(dto.getTestCases()));
            }
        } catch (Exception e) {
            log.error("将 DTO 字段转换为实体 JSON 时出错", e);
        }

        return entity;
    }

    /** 转换为面向前端的 VO，含 difyApiKey、templateGraph、difyGraph 供编辑与画布展示。 */
    public TaskVO toVO(TaskRepository entity) {
        if (entity == null) return null;
        TaskVO vo = new TaskVO();
        vo.setId(entity.getId());
        vo.setName(entity.getName());
        vo.setDescription(entity.getDescription());
        vo.setDifyAppId(entity.getDifyAppId());
        vo.setDifyApiKey(entity.getDifyApiKey());
        vo.setTaskType(entity.getTaskType());
        vo.setDifficulty(entity.getDifficulty());
        vo.setTags(tagsFromString(entity.getTags()));
        vo.setSortOrder(entity.getSortOrder() != null ? entity.getSortOrder() : 0);
        vo.setCreatedAt(entity.getCreatedAt());
        vo.setUpdatedAt(entity.getUpdatedAt());
        vo.setPublishStatus(entity.getPublishStatus());
        vo.setPublishedAt(entity.getPublishedAt());
        vo.setDifyAppName(entity.getDifyAppName());
        vo.setDifyAppMode(entity.getDifyAppMode());
        vo.setDifyGraphUpdatedAt(entity.getDifyGraphUpdatedAt());
        try {
            if (entity.getTemplateGraph() != null) {
                vo.setTemplateGraph(objectMapper.readValue(entity.getTemplateGraph(), Map.class));
            }
            if (entity.getDifyGraph() != null) {
                vo.setDifyGraph(objectMapper.readValue(entity.getDifyGraph(), Map.class));
            }
            if (entity.getStandardStepProtocol() != null) {
                vo.setStandardStepProtocol(objectMapper.readValue(entity.getStandardStepProtocol(), Object.class));
            }
            if (entity.getTestCases() != null && !entity.getTestCases().isBlank()) {
                vo.setTestCases(objectMapper.readValue(entity.getTestCases(), new TypeReference<List<TestCaseDTO>>() {}));
            }
        } catch (Exception e) {
            log.error("将实体 JSON 字段转换为 VO 时出错", e);
        }
        return vo;
    }

    /** 转换为列表 DTO（不包含大字段 difyGraph、templateGraph、testCases、standardStepProtocol） */
    public TaskListDTO toListDTO(TaskRepository entity) {
        if (entity == null) return null;
        TaskListDTO dto = new TaskListDTO();
        dto.setId(entity.getId());
        dto.setName(entity.getName());
        dto.setDescription(entity.getDescription());
        dto.setTaskType(entity.getTaskType());
        dto.setDifficulty(entity.getDifficulty());
        dto.setTags(tagsFromString(entity.getTags()));
        dto.setSortOrder(entity.getSortOrder() != null ? entity.getSortOrder() : 0);
        dto.setPublishStatus(entity.getPublishStatus());
        return dto;
    }
}
