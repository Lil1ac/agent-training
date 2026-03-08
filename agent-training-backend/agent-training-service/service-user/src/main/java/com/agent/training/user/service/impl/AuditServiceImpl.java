package com.agent.training.user.service.impl;

import com.agent.training.user.entity.AuditLog;
import com.agent.training.user.mapper.AuditLogMapper;
import com.agent.training.user.service.AuditService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
public class AuditServiceImpl extends ServiceImpl<AuditLogMapper, AuditLog> implements AuditService {

    @Override
    public void save(UUID operatorId, String action, String targetId, String summary, String ip) {
        AuditLog log = new AuditLog();
        log.setOperatorId(operatorId);
        log.setAction(action);
        log.setTargetId(targetId);
        log.setSummary(summary);
        log.setIp(ip);
        log.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        save(log);
    }

    @Override
    public List<AuditLog> list(UUID operatorId, String action, String fromDate, String toDate, int page, int size) {
        LambdaQueryWrapper<AuditLog> q = new LambdaQueryWrapper<>();
        if (operatorId != null) {
            q.eq(AuditLog::getOperatorId, operatorId);
        }
        if (StringUtils.hasText(action)) {
            q.eq(AuditLog::getAction, action);
        }
        if (StringUtils.hasText(fromDate)) {
            try {
                OffsetDateTime from = OffsetDateTime.of(LocalDate.parse(fromDate).atStartOfDay(), ZoneOffset.UTC);
                q.ge(AuditLog::getCreatedAt, from);
            } catch (Exception ignored) {}
        }
        if (StringUtils.hasText(toDate)) {
            try {
                OffsetDateTime to = OffsetDateTime.of(LocalDate.parse(toDate).plusDays(1).atStartOfDay(), ZoneOffset.UTC);
                q.lt(AuditLog::getCreatedAt, to);
            } catch (Exception ignored) {}
        }
        q.orderByDesc(AuditLog::getCreatedAt);
        int safeSize = size <= 0 ? 20 : Math.min(size, 100);
        int safePage = page <= 0 ? 1 : page;
        Page<AuditLog> pageParam = new Page<>(safePage, safeSize);
        return page(pageParam, q).getRecords();
    }

    @Override
    public long count(UUID operatorId, String action, String fromDate, String toDate) {
        LambdaQueryWrapper<AuditLog> q = new LambdaQueryWrapper<>();
        if (operatorId != null) {
            q.eq(AuditLog::getOperatorId, operatorId);
        }
        if (StringUtils.hasText(action)) {
            q.eq(AuditLog::getAction, action);
        }
        if (StringUtils.hasText(fromDate)) {
            try {
                OffsetDateTime from = OffsetDateTime.of(LocalDate.parse(fromDate).atStartOfDay(), ZoneOffset.UTC);
                q.ge(AuditLog::getCreatedAt, from);
            } catch (Exception ignored) {}
        }
        if (StringUtils.hasText(toDate)) {
            try {
                OffsetDateTime to = OffsetDateTime.of(LocalDate.parse(toDate).plusDays(1).atStartOfDay(), ZoneOffset.UTC);
                q.lt(AuditLog::getCreatedAt, to);
            } catch (Exception ignored) {}
        }
        return count(q);
    }
}
