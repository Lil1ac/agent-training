package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.core.dto.LabRunRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

/** 摘要对应调用者提交的参数，重试时不会重新读取已变化的存档图来计算摘要。 */
public record WorkflowRunKey(UUID requestId, String fingerprint) {

    public static WorkflowRunKey from(LabRunRequest request, String operation, ObjectMapper mapper) {
        Map<String, Object> payload = mapper.convertValue(request, new TypeReference<>() {});
        payload.remove("requestId");
        payload.remove("userId");
        payload.remove("taskId");
        payload.put("operation", operation);
        try {
            byte[] canonical = mapper.writer(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsBytes(payload);
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical);
            UUID id = request.getRequestId() == null ? UUID.randomUUID() : request.getRequestId();
            return new WorkflowRunKey(id, HexFormat.of().formatHex(digest));
        } catch (JsonProcessingException e) {
            throw new BusinessException("bad_run_request", "运行参数无法序列化");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
