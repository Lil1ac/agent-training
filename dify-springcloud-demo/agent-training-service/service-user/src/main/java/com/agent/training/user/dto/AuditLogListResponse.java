package com.agent.training.user.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class AuditLogListResponse implements Serializable {
    private List<AuditLogDTO> list;
    private long total;

    public AuditLogListResponse(List<AuditLogDTO> list, long total) {
        this.list = list;
        this.total = total;
    }
}
