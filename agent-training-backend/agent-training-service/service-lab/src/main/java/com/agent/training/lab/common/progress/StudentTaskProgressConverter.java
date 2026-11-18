package com.agent.training.lab.common.progress;

import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.core.dto.LabStateDTO;
import com.agent.training.lab.core.dto.StudentStandardStateDTO;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
public class StudentTaskProgressConverter {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<Object>> OBJECT_LIST_TYPE = new TypeReference<>() {};

    private static final ObjectMapper JSON = new ObjectMapper();

    public LabStateDTO toLabStateDTO(StudentTaskProgress progress) {
        return org.mapstruct.factory.Mappers.getMapper(
                com.agent.training.lab.common.progress.entity.StudentTaskProgressToLabStateDTOMapper.class).convert(progress);
    }
    public StudentWorkflowDTO toStudentWorkflowDTO(StudentTaskProgress progress) {
        return org.mapstruct.factory.Mappers.getMapper(
                com.agent.training.lab.common.progress.entity.StudentTaskProgressToStudentWorkflowDTOMapper.class).convert(progress);
    }
    public StudentStandardStateDTO toStandardStateDTO(StudentTaskProgress progress) {
        return org.mapstruct.factory.Mappers.getMapper(
                com.agent.training.lab.common.progress.entity.StudentTaskProgressToStudentStandardStateDTOMapper.class).convert(progress);
    }

    public static Object readObject(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return JSON.readValue(json, Object.class);
        } catch (Exception e) {
            return null;
        }
    }

    public static Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return JSON.readValue(json, MAP_TYPE);
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    public static List<Object> readObjectList(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        try {
            List<Object> list = JSON.readValue(json, OBJECT_LIST_TYPE);
            return list != null ? list : Collections.emptyList();
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    public static List<String> readStringList(String json) {
        return readObjectList(json).stream()
                .filter(Objects::nonNull)
                .map(Object::toString)
                .toList();
    }
}
