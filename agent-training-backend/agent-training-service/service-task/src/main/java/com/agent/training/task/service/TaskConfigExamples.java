package com.agent.training.task.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class TaskConfigExamples {
    private final JsonNode meetingNotes;

    public TaskConfigExamples(ObjectMapper mapper) throws IOException {
        // 内置示例与 Skill 产物使用同一导入格式，避免单独维护草稿写入逻辑。
        try (var input = new ClassPathResource("task-config-examples/meeting-notes.json").getInputStream()) {
            meetingNotes = mapper.readTree(input);
        }
    }

    public JsonNode meetingNotes() {
        return meetingNotes.deepCopy();
    }
}
