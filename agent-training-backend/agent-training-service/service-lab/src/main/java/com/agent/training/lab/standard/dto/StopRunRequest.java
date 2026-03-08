package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.util.UUID;

/**
 * 停止标准演练流式运行请求。
 * difyTaskId 为 Dify 流式 SSE 事件中的 task_id，与 run 时一致。
 */
@Data
public class StopRunRequest {
    private UUID userId;
    private UUID taskId;
    /** Dify 流式事件中的 task_id，用于调用 POST /workflows/tasks/:task_id/stop */
    private String difyTaskId;
}
