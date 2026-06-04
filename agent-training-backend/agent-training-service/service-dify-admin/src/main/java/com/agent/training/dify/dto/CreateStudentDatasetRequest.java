package com.agent.training.dify.dto;

import lombok.Data;

import java.util.UUID;

@Data
public class CreateStudentDatasetRequest {
    private String name;
    private String description;
    /** 可选：从某个任务入口创建时记录来源，便于教师按任务回看。 */
    private UUID sourceTaskId;
}
