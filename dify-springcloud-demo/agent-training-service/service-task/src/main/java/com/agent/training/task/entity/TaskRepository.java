package com.agent.training.task.entity;

import com.agent.training.common.entity.BaseEntity;
import com.agent.training.common.handler.StringToJsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.OffsetDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "task_repository", autoResultMap = true)
public class TaskRepository extends BaseEntity {
    
    @TableField("name")
    private String name;
    
    @TableField("description")
    private String description;
    
    @TableField("dify_app_id")
    private String difyAppId;
    
    @TableField("dify_api_key")
    private String difyApiKey;

    /**
     * 任务底图 (JSON String)
     */
    @TableField(value = "template_graph", typeHandler = StringToJsonbTypeHandler.class)
    private String templateGraph;

    @TableField("task_type")
    private String taskType;

    /**
     * 标准演练 Step Protocol (JSON String)
     */
    @TableField(value = "standard_step_protocol", typeHandler = StringToJsonbTypeHandler.class)
    private String standardStepProtocol;
    
    @TableField("difficulty")
    private String difficulty;

    /** 任务标签，逗号分隔，如：循环,对话,工具调用。首页按 tag 分组展示 */
    @TableField("tags")
    private String tags;

    /** 显示顺序，数值越小越靠前，教师可自定义 */
    @TableField("sort_order")
    private Integer sortOrder;

    /**
     * 参考答案 (JSON String)
     */
    @TableField(value = "dify_graph", typeHandler = StringToJsonbTypeHandler.class)
    private String difyGraph;

    /**
     * 发布状态：DRAFT（草稿，不对学生可见）/PUBLISHED（已发布，对学生可见）
     */
    @TableField("publish_status")
    private String publishStatus;

    /**
     * 发布时间
     */
    @TableField("published_at")
    private OffsetDateTime publishedAt;

    /**
     * Dify App 名称快照
     */
    @TableField("dify_app_name")
    private String difyAppName;

    /**
     * Dify App 类型快照（workflow/chatbot/agent 等）
     */
    @TableField("dify_app_mode")
    private String difyAppMode;

    /**
     * 拉取答案更新时间
     */
    @TableField("dify_graph_updated_at")
    private OffsetDateTime difyGraphUpdatedAt;

    /**
     * 建议测试用例 (JSON String), [{ "question": "", "hint": "" }]
     */
    @TableField(value = "test_cases", typeHandler = StringToJsonbTypeHandler.class)
    private String testCases;
}
