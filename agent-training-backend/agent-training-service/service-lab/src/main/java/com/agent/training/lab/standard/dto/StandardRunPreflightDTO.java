package com.agent.training.lab.standard.dto;

import lombok.Data;

/**
 * 标准演练发起流式运行前的预检：由后端根据运行锁与运行登记判断是否已有进行中的实验。
 */
@Data
public class StandardRunPreflightDTO {

    /**
     * 为 true 时不应再发起 /run/stream 等 SSE，与 {@code workflow_running} 语义一致。
     */
    private boolean running;
}
