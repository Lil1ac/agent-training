package com.agent.training.task.entity;

import com.agent.training.common.entity.BaseEntity;
import com.agent.training.common.handler.StringToJsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "task_repository", autoResultMap = true)
@io.github.linpeilie.annotations.AutoMappers({
    @io.github.linpeilie.annotations.AutoMapper(target = com.agent.training.task.dto.TaskDTO.class),
    @io.github.linpeilie.annotations.AutoMapper(target = com.agent.training.task.dto.TaskListDTO.class, reverseConvertGenerate = false)
})
public class TaskRepository extends BaseEntity {

    /** 仅用于实时监控授权。独立修改，避免编辑草稿或发布时覆盖授权。 */
    @TableField(value = "runtime_monitor_teacher_id", select = false, updateStrategy = FieldStrategy.NEVER)
    private UUID runtimeMonitorTeacherId;
    
    @TableField("name")
    private String name;
    
    @TableField("description")
    private String description;
    
    @TableField("dify_app_id")
    private String difyAppId;

    /**
     * 任务底图 (JSON String)
     */
    @TableField(value = "template_graph", typeHandler = StringToJsonbTypeHandler.class)
    @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.task.dto.TaskDTO.class, target = "templateGraph", expression = "java(com.agent.training.task.converter.TaskJsonMapping.map(source.getTemplateGraph()))")
    @io.github.linpeilie.annotations.ReverseAutoMapping(target = "templateGraph", expression = "java(com.agent.training.task.converter.TaskJsonMapping.json(source.getTemplateGraph()))")
    private String templateGraph;

    @TableField("task_type")
    private String taskType;

    /**
     * 标准演练 Step Protocol (JSON String)
     */
    @TableField(value = "standard_step_protocol", typeHandler = StringToJsonbTypeHandler.class)
    @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.task.dto.TaskDTO.class, target = "standardStepProtocol", expression = "java(com.agent.training.task.converter.TaskJsonMapping.object(source.getStandardStepProtocol()))")
    @io.github.linpeilie.annotations.ReverseAutoMapping(target = "standardStepProtocol", expression = "java(com.agent.training.task.converter.TaskJsonMapping.json(source.getStandardStepProtocol()))")
    private String standardStepProtocol;
    
    @TableField("difficulty")
    private String difficulty;

    /** 任务标签，逗号分隔，如：循环,对话,工具调用。首页按 tag 分组展示 */
    @TableField("tags")
    @io.github.linpeilie.annotations.AutoMappings({
        @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.task.dto.TaskDTO.class, target = "tags", expression = "java(com.agent.training.task.converter.TaskJsonMapping.tags(source.getTags()))"),
        @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.task.dto.TaskListDTO.class, target = "tags", expression = "java(com.agent.training.task.converter.TaskJsonMapping.tags(source.getTags()))")
    })
    @io.github.linpeilie.annotations.ReverseAutoMapping(target = "tags", expression = "java(com.agent.training.task.converter.TaskJsonMapping.tagsJson(source.getTags()))")
    private String tags;

    /** 显示顺序，数值越小越靠前，教师可自定义 */
    @TableField("sort_order")
    private Integer sortOrder;

    /**
     * 参考答案 (JSON String)
     */
    @TableField(value = "dify_graph", typeHandler = StringToJsonbTypeHandler.class)
    @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.task.dto.TaskDTO.class, target = "difyGraph", expression = "java(com.agent.training.task.converter.TaskJsonMapping.map(source.getDifyGraph()))")
    @io.github.linpeilie.annotations.ReverseAutoMapping(target = "difyGraph", expression = "java(com.agent.training.task.converter.TaskJsonMapping.json(source.getDifyGraph()))")
    private String difyGraph;

    /**
     * 发布状态：DRAFT（草稿，不对学生可见）/PUBLISHED（已发布，对学生可见）
     */
    @TableField("publish_status")
    @io.github.linpeilie.annotations.ReverseAutoMapping(target = "publishStatus", ignore = true)
    private String publishStatus;

    @TableField("published_version_id")
    @io.github.linpeilie.annotations.ReverseAutoMapping(target = "publishedVersionId", ignore = true)
    private java.util.UUID publishedVersionId;

    /**
     * 发布时间
     */
    @TableField("published_at")
    @io.github.linpeilie.annotations.ReverseAutoMapping(target = "publishedAt", ignore = true)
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
    @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.task.dto.TaskDTO.class, target = "testCases", expression = "java(com.agent.training.task.converter.TaskJsonMapping.testCases(source.getTestCases()))")
    @io.github.linpeilie.annotations.ReverseAutoMapping(target = "testCases", expression = "java(com.agent.training.task.converter.TaskJsonMapping.json(source.getTestCases()))")
    private String testCases;
}
