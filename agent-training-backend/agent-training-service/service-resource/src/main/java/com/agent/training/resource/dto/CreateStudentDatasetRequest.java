package com.agent.training.resource.dto;

import lombok.Data;

import java.util.UUID;

@Data
public class CreateStudentDatasetRequest {
    private String name;
    private String description;
    /** 可选：从某个任务入口创建时记录来源，便于教师按任务回看。 */
    private UUID sourceTaskId;
    private KnowledgeDatasetSettings settings;
    /** 仅教师可以创建供学生读取的共享资料库。 */
    private boolean sharedForGrading;
}
