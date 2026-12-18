package com.agent.training.task.dto;

import java.util.UUID;

/** Task 传给运行服务的教学设计输入和已选平台模型标识。 */
public record TaskAuthoringRequest(UUID teacherId, String provider, String model, String instructions, String requirement,
                                   String material, String practiceProfile) {
    public TaskAuthoringRequest(UUID teacherId, String provider, String model, String instructions, String requirement,
                                String material) {
        this(teacherId, provider, model, instructions, requirement, material, null);
    }
    public TaskAuthoringRequest(UUID teacherId, String provider, String model, String instructions, String requirement) {
        this(teacherId, provider, model, instructions, requirement, null);
    }
    public record Result(String text) {}
}
