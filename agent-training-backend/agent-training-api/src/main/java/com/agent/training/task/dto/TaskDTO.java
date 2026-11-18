package com.agent.training.task.dto;

import lombok.Data;
import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Data
public class TaskDTO implements Serializable {
    /**
     * 主键ID
     */
    private UUID id;

    /** 不可变发布版本；教师草稿通过发布操作才能变更此指针。 */
    private UUID publishedVersionId;

    /** 仅表示发布版本启用了会议纪要判题，隐藏用例由独立的内部契约提供。 */
    private Boolean meetingNotesGradingEnabled;

    /** 只公开当前发布版本的知识问答判题开关。 */
    private Boolean knowledgeQaGradingEnabled;

    /** 通用判题启用标记。隐藏规则与用例使用独立的内部契约。 */
    private Boolean genericGradingEnabled;

    /**
     * 任务模板底图（给学生的初始图）
     */
    private Map<String, Object> templateGraph;

    /**
     * 任务名称
     */
    private String name;

    /**
     * 任务描述
     */
    private String description;

    /**
     * Dify应用ID
     */
    private String difyAppId;

    /**
     * 任务类型
     */
    private String taskType;

    /**
     * 标准演练 Step Protocol（JSON 格式，后端下发给前端）
     */
    private Object standardStepProtocol;

    /**
     * Dify 实际工作流（从 Console draft 拉取的 graph/features/hash）
     */
    private Map<String, Object> difyGraph;

    /**
     * 任务难度：简单、中等、困难
     */
    private String difficulty;

    /**
     * 任务标签，如：循环、对话、工具调用。一个任务可多选，首页按 tag 分组
     */
    private List<String> tags;

    /**
     * 显示顺序，数值越小越靠前
     */
    private Integer sortOrder;

    /**
     * 创建时间
     */
    private OffsetDateTime createdAt;

    /**
     * 更新时间
     */
    private OffsetDateTime updatedAt;

    /**
     * 发布状态：DRAFT/PUBLISHED
     */
    private String publishStatus;

    /**
     * 发布时间
     */
    private OffsetDateTime publishedAt;

    /**
     * Dify App 名称快照
     */
    private String difyAppName;

    /**
     * Dify App 类型快照（workflow/chatbot/agent 等）
     */
    private String difyAppMode;

    /**
     * 拉取答案更新时间
     */
    private OffsetDateTime difyGraphUpdatedAt;

    /**
     * 建议测试用例（编排后测试用），question + hint
     */
    private List<TestCaseDTO> testCases;
}
