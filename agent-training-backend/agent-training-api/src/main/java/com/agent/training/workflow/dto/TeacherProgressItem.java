package com.agent.training.workflow.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * 教师端：学生×任务进度项（仅进度状态，不含 graphData 等敏感字段）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TeacherProgressItem {
    private UUID userId;
    private UUID taskId;
    /** NOT_STARTED / IN_PROGRESS / SUBMITTED */
    private String progressStatus;
    private String lastRunId;
}
