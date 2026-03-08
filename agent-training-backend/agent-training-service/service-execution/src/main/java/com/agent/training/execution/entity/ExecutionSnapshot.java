package com.agent.training.execution.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.agent.training.common.handler.JacksonTypeHandler;
import lombok.Data;

import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@TableName(value = "execution_snapshot", autoResultMap = true)
public class ExecutionSnapshot {
    @TableId
    private UUID id;
    @TableField("execution_trace_id")
    private UUID executionTraceId;
    @TableField("user_id")
    private UUID userId;
    @TableField("task_id")
    private UUID taskId;
    @TableField("node_id")
    private String nodeId;
    @TableField("node_index")
    private Integer nodeIndex;
    @TableField(value = "snapshot_data", typeHandler = JacksonTypeHandler.class)
    private Object snapshotData;
    @TableField("created_at")
    private OffsetDateTime createdAt;
}
