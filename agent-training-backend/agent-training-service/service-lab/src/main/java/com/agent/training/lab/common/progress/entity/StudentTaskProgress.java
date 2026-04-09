package com.agent.training.lab.common.progress.entity;

import com.agent.training.common.entity.BaseEntity;
import com.agent.training.common.handler.StringToJsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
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
public class StudentTaskProgress extends BaseEntity {

    @TableField("user_id")
    private UUID userId;

    @TableField("task_id")
    private UUID taskId;

    private String mode;  // 'standard' 或 'experiment'

    @TableField(value = "graph_data", typeHandler = StringToJsonbTypeHandler.class)
    private String graphData;

    @TableField(value = "completed_steps", typeHandler = StringToJsonbTypeHandler.class)
    private String completedSteps;

    @TableField("current_step_index")
    private Integer currentStepIndex;

    @TableField("protocol_version")
    private String protocolVersion;

    private String name;

    @TableField("last_run_id")
    private String lastRunId;

    private String status;
}
