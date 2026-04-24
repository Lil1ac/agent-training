package com.agent.training.execution.dto;

import lombok.Data;

import java.util.List;

@Data
public class ExecutionTraceListResponse {
    private List<ExecutionTraceListDTO> list;
    private long total;

    public ExecutionTraceListResponse(List<ExecutionTraceListDTO> list, long total) {
        this.list = list;
        this.total = total;
    }
}
