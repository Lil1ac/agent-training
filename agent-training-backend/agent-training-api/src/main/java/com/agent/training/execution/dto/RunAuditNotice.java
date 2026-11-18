package com.agent.training.execution.dto;

import java.util.UUID;

/** 消息只定位不可变的终态审计，完整节点输入输出仅经内部鉴权接口传输。 */
public record RunAuditNotice(int version, UUID runId) {
    public static final int VERSION = 1;
    public static final String QUEUE = "agent-training.run-audit.v1";
    public static final String DEAD = QUEUE + ".dead";
    public enum Transport { FEIGN, RABBITMQ }
}
