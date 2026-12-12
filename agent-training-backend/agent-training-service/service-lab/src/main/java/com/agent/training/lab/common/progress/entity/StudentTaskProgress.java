package com.agent.training.lab.common.progress.entity;

import com.agent.training.common.entity.BaseEntity;
import com.agent.training.common.handler.StringToJsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.UUID;

/**
 * 统一学生任务进度实体（标准演练与实验台共用）。
 * 映射表 student_workflow，含标准模式字段 current_step_index、protocol_version。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "student_workflow", autoResultMap = true)
@io.github.linpeilie.annotations.AutoMappers({
    @io.github.linpeilie.annotations.AutoMapper(target = com.agent.training.lab.core.dto.LabStateDTO.class, reverseConvertGenerate = false),
    @io.github.linpeilie.annotations.AutoMapper(target = com.agent.training.lab.core.dto.StudentStandardStateDTO.class, reverseConvertGenerate = false),
    @io.github.linpeilie.annotations.AutoMapper(target = com.agent.training.workflow.dto.StudentWorkflowDTO.class, reverseConvertGenerate = false)
})
public class StudentTaskProgress extends BaseEntity {

    @TableField("user_id")
    private UUID userId;

    @TableField("task_id")
    private UUID taskId;
    private UUID examId;
    /** 本次进度/运行使用的不可变任务发布版本；历史未知版本为 null。 */
    private UUID taskVersionId;

    private String mode;  // 'standard' 或 'experiment'

    @TableField(value = "graph_data", typeHandler = StringToJsonbTypeHandler.class)
    @io.github.linpeilie.annotations.AutoMappings({
    @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.lab.core.dto.LabStateDTO.class, target = "graphData", expression = "java(com.agent.training.lab.common.progress.StudentTaskProgressConverter.readObject(source.getGraphData()))"),
        @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.lab.core.dto.StudentStandardStateDTO.class, target = "graphData", expression = "java(com.agent.training.lab.common.progress.StudentTaskProgressConverter.readObject(source.getGraphData()))"),
        @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.workflow.dto.StudentWorkflowDTO.class, target = "graphData", expression = "java(com.agent.training.lab.common.progress.StudentTaskProgressConverter.readMap(source.getGraphData()))")
    })
    private String graphData;

    @TableField(value = "completed_steps", typeHandler = StringToJsonbTypeHandler.class)
    @io.github.linpeilie.annotations.AutoMappings({
    @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.lab.core.dto.LabStateDTO.class, target = "completedSteps", expression = "java(com.agent.training.lab.common.progress.StudentTaskProgressConverter.readStringList(source.getCompletedSteps()))"),
        @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.lab.core.dto.StudentStandardStateDTO.class, target = "completedSteps", expression = "java(com.agent.training.lab.common.progress.StudentTaskProgressConverter.readStringList(source.getCompletedSteps()))"),
        @io.github.linpeilie.annotations.AutoMapping(targetClass = com.agent.training.workflow.dto.StudentWorkflowDTO.class, target = "completedSteps", expression = "java(com.agent.training.lab.common.progress.StudentTaskProgressConverter.readObjectList(source.getCompletedSteps()))")
    })
    private String completedSteps;

    @TableField("current_step_index")
    private Integer currentStepIndex;

    @TableField("protocol_version")
    private String protocolVersion;

    private String name;

    @TableField(value = "last_run_id", insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private String lastRunId;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private long graphRevision;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private UUID submittedRunId;

    private String status;

    public void requireTaskVersion(com.agent.training.task.dto.TaskDTO task) {
        if (task == null || !java.util.Objects.equals(taskVersionId, task.getPublishedVersionId())) {
            throw new com.agent.training.common.exception.BusinessException("task_version_changed",
                    "任务已发布新版本，请先重置进度或重置为模板后继续；历史运行记录仍可查看");
        }
    }
}
