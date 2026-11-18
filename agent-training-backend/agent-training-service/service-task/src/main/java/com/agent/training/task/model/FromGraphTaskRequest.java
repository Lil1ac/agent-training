package com.agent.training.task.model;

import java.util.Map;

/** 教师直接导入的工作流图。 */
public record FromGraphTaskRequest(String name, String mode, Map<String, Object> graph) {
}
