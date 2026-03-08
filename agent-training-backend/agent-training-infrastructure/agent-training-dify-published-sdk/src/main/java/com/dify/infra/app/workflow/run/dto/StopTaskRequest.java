package com.dify.infra.app.workflow.run.dto;

import lombok.Data;

/**
 * 停止流式任务请求体（service-api）。
 * <p>
 * 对应 API：POST /v1/workflows/tasks/:task_id/stop。仅对流式 run 有效；user 必须与发起 run 时一致。
 * </p>
 */
@Data
public class StopTaskRequest {

    /** 用户标识，必须与执行 run 时传入的 user 一致。 */
    private String user;
}
