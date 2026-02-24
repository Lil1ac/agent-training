package com.dify.infra.app.workflow.run.dto;

import lombok.Data;

/**
 * 停止任务响应体。
 */
@Data
public class StopTaskResponse {

    /**
     * 固定为 success
     */
    private String result;
}
