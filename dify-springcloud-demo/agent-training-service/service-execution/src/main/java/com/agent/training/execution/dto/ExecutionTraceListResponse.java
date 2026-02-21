package com.agent.training.execution.dto;

import com.agent.training.execution.entity.ExecutionTrace;
import lombok.Data;

import java.util.List;

@Data
public class ExecutionTraceListResponse {
    private List<ExecutionTrace> list;
    private long total;

    public ExecutionTraceListResponse(List<ExecutionTrace> list, long total) {
        this.list = list;
        this.total = total;
    }
}
