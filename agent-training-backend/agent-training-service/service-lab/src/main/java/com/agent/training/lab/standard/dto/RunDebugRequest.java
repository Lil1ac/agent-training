package com.agent.training.lab.standard.dto;

import lombok.Data;

import java.util.List;
import java.util.UUID;

@Data
public class RunDebugRequest {
    private UUID userId;
    private UUID taskId;
    private Object inputs;
    /** 断点节点 ID 列表，执行到这些节点时暂停并等待「继续执行」 */
    private List<String> breakpoints;
}
