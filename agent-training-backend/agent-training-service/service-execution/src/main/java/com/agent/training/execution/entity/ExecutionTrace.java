package com.agent.training.execution.entity;

import com.agent.training.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableName;
import com.agent.training.common.handler.JacksonTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.util.UUID;


@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "execution_trace", autoResultMap = true)
@io.github.linpeilie.annotations.AutoMappers({
    @io.github.linpeilie.annotations.AutoMapper(target = com.agent.training.execution.dto.ExecutionTraceDTO.class),
    @io.github.linpeilie.annotations.AutoMapper(target = com.agent.training.execution.dto.ExecutionTraceListDTO.class, reverseConvertGenerate = false)
})
public class ExecutionTrace extends BaseEntity {
    private UUID userId;
    private UUID taskId;
    /** 本次进度/运行使用的不可变任务发布版本；历史未知版本为 null。 */
    private UUID taskVersionId;
    private UUID workflowId;
    private String runId;
    /**
     * 执行模式：STANDARD | EXPERIMENT
     */
    private String executionMode;
    private String status;
    private Long durationMs;
    
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Object inputs;
    
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Object outputs;

    @TableField(typeHandler = JacksonTypeHandler.class)
    private Object parsedLogs;

    /** 聊天工作流：会话 ID，同会话多轮共用一个 conversation_id，用于运行记录按会话合并展示 */
    @TableField("conversation_id")
    private String conversationId;
}
