package com.agent.training.user.service;

import com.agent.training.user.entity.AuditLog;

import java.util.List;
import java.util.UUID;

public interface AuditService {

    void save(UUID operatorId, String action, String targetId, String summary, String ip);

    /** 教师端：分页查询审计日志 */
    List<AuditLog> list(UUID operatorId, String action, String fromDate, String toDate, int page, int size);

    long count(UUID operatorId, String action, String fromDate, String toDate);
}
