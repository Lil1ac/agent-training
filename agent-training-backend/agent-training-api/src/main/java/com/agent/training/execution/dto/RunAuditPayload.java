package com.agent.training.execution.dto;

import java.util.UUID;

/** 已确认的回放只返回回执状态，Lab 此时已经释放审计载荷。 */
public record RunAuditPayload(UUID runId, boolean delivered, ExecutionTraceDTO trace) {}
