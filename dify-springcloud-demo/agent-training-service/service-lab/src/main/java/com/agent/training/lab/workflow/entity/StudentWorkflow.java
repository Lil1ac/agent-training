package com.agent.training.lab.workflow.entity;

import com.agent.training.common.entity.BaseEntity;
import com.agent.training.common.handler.StringToJsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.UUID;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "student_workflow", autoResultMap = true)
public class StudentWorkflow extends BaseEntity {
    @TableField("user_id")
    private UUID userId;

    @TableField("task_id")
    private UUID taskId;

    private String name;

    @TableField(value = "graph_data", typeHandler = StringToJsonbTypeHandler.class)
    private String graphData;

    @TableField(value = "completed_steps", typeHandler = StringToJsonbTypeHandler.class)
    private String completedSteps;

    @TableField("current_step_index")
    private Integer currentStepIndex;

    @TableField("protocol_version")
    private String protocolVersion;

    @TableField("last_run_id")
    private String lastRunId;

    private String status;
}
