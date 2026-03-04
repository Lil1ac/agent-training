package com.agent.training.execution.entity;

import com.agent.training.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;
import com.agent.training.common.handler.JacksonTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.util.UUID;
import java.util.Map;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "execution_trace", autoResultMap = true)
public class ExecutionTrace extends BaseEntity {
    private UUID userId;
    private UUID taskId;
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

    /** 结果评价：satisfied | unsatisfied | null */
    private String feedback;

    /** Bad Case 标记：logic_hallucination / retrieval_fail / format_error / timeout / other，仅失败/停止时使用 */
    @TableField("bad_case_tag")
    private String badCaseTag;

    /** 对比实验组 ID，同组两条记录相同 */
    @TableField("comparison_group_id")
    private UUID comparisonGroupId;

    /** 聊天工作流：会话 ID，同会话多轮共用一个 conversation_id，用于运行记录按会话合并展示 */
    @TableField("conversation_id")
    private String conversationId;
}
