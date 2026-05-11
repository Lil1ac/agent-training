package com.agent.training.lab.common.progress;

import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.core.dto.LabStateDTO;
import com.agent.training.lab.core.dto.StudentStandardStateDTO;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class StudentTaskProgressConverter {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<Object>> OBJECT_LIST_TYPE = new TypeReference<>() {};

    private final ObjectMapper objectMapper;

    public LabStateDTO toLabStateDTO(StudentTaskProgress progress) {
        if (progress == null) {
            return null;
        }
        LabStateDTO dto = new LabStateDTO();
        dto.setId(progress.getId());
        dto.setUserId(progress.getUserId());
        dto.setTaskId(progress.getTaskId());
        dto.setName(progress.getName());
        dto.setLastRunId(progress.getLastRunId());
        dto.setStatus(progress.getStatus());
        dto.setCurrentStepIndex(progress.getCurrentStepIndex());
        dto.setProtocolVersion(progress.getProtocolVersion());
        dto.setCreatedAt(progress.getCreatedAt());
        dto.setUpdatedAt(progress.getUpdatedAt());
        dto.setMode(progress.getMode());
        dto.setGraphData(readObject(progress.getGraphData()));
        dto.setCompletedSteps(readStringList(progress.getCompletedSteps()));
        return dto;
    }

    public StudentWorkflowDTO toStudentWorkflowDTO(StudentTaskProgress progress) {
        if (progress == null) {
            return null;
        }
        StudentWorkflowDTO dto = new StudentWorkflowDTO();
        dto.setId(progress.getId());
        dto.setUserId(progress.getUserId());
        dto.setTaskId(progress.getTaskId());
        dto.setName(progress.getName());
        dto.setLastRunId(progress.getLastRunId());
        dto.setStatus(progress.getStatus());
        dto.setCreatedAt(progress.getCreatedAt());
        dto.setUpdatedAt(progress.getUpdatedAt());
        dto.setGraphData(readMap(progress.getGraphData()));
        dto.setCompletedSteps(readObjectList(progress.getCompletedSteps()));
        return dto;
    }

    public StudentStandardStateDTO toStandardStateDTO(StudentTaskProgress progress) {
        if (progress == null) {
            return null;
        }
        StudentStandardStateDTO dto = new StudentStandardStateDTO();
        dto.setId(progress.getId());
        dto.setUserId(progress.getUserId());
        dto.setTaskId(progress.getTaskId());
        dto.setStatus(progress.getStatus());
        dto.setCurrentStepIndex(progress.getCurrentStepIndex());
        dto.setProtocolVersion(progress.getProtocolVersion());
        dto.setCreatedAt(progress.getCreatedAt());
        dto.setUpdatedAt(progress.getUpdatedAt());
        dto.setCompletedSteps(readStringList(progress.getCompletedSteps()));
        dto.setGraphData(readObject(progress.getGraphData()));
        return dto;
    }

    private Object readObject(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(json, MAP_TYPE);
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private List<Object> readObjectList(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        try {
            List<Object> list = objectMapper.readValue(json, OBJECT_LIST_TYPE);
            return list != null ? list : Collections.emptyList();
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private List<String> readStringList(String json) {
        return readObjectList(json).stream()
                .filter(Objects::nonNull)
                .map(Object::toString)
                .toList();
    }
}
