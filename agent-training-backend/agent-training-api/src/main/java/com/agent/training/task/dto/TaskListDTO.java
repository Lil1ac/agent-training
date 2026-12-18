package com.agent.training.task.dto;

import lombok.Data;
import java.io.Serializable;
import java.util.List;
import java.util.UUID;

/**
 * 任务列表 DTO（轻量级，列表接口使用）
 * 不包含 description、referenceGraph、templateGraph、testCases、standardStepProtocol 等列表页不需要的字段
 */
@Data
public class TaskListDTO implements Serializable {
    private UUID id;
    private UUID publishedVersionId;
    private String practiceCode;
    private String name;
    private String taskType;
    private String difficulty;
    private List<String> tags;
    private Integer sortOrder;
    private String publishStatus;
}
