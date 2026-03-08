package com.agent.training.task.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 任务视图对象，面向前端展示。含 difyApiKey（编辑回显）、templateGraph、difyGraph（画布与答案预览）。
 */
@Data
public class TaskVO implements Serializable {
    private UUID id;
    private Map<String, Object> templateGraph;
    private String name;
    private String description;
    private String difyAppId;
    private String difyApiKey;
    private String taskType;
    private Object standardStepProtocol;
    private String difficulty;
    private List<String> tags;
    private Integer sortOrder;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private String publishStatus;
    private OffsetDateTime publishedAt;
    private String difyAppName;
    private String difyAppMode;
    private OffsetDateTime difyGraphUpdatedAt;
    private Map<String, Object> difyGraph;

    /**
     * 建议测试用例（编排后测试用）
     */
    private Object testCases;
}
