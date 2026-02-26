package com.agent.training.lab.standard.entity;

import com.agent.training.common.entity.BaseEntity;
import com.agent.training.common.handler.StringToJsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.UUID;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "student_standard_state", autoResultMap = true)
public class StudentStandardState extends BaseEntity {
    @TableField("user_id")
    private UUID userId;

    @TableField("task_id")
    private UUID taskId;

    @TableField("current_step_index")
    private Integer currentStepIndex;

    @TableField(value = "completed_steps", typeHandler = StringToJsonbTypeHandler.class)
    private String completedSteps;

    @TableField(value = "graph_data", typeHandler = StringToJsonbTypeHandler.class)
    private String graphData;

    @TableField("protocol_version")
    private String protocolVersion;
}

