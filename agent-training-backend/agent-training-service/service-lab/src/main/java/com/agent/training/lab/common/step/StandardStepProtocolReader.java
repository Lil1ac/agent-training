package com.agent.training.lab.common.step;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.core.dto.StandardStepProtocolDTO;
import com.agent.training.task.dto.TaskDTO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.util.Collections;
import java.util.HexFormat;
import java.util.TreeMap;
import java.util.UUID;

/** 协议解析和内容版本只有一个来源，创建进度、重置和运行门禁使用同一规则。 */
@Component
@RequiredArgsConstructor
public class StandardStepProtocolReader {

    private final ObjectMapper mapper;

    public StandardStepProtocolDTO read(TaskDTO task, UUID taskId) {
        try {
            Object raw = task == null ? null : task.getStandardStepProtocol();
            StandardStepProtocolDTO protocol = raw == null ? new StandardStepProtocolDTO()
                    : mapper.convertValue(raw, StandardStepProtocolDTO.class);
            protocol.setMode("STANDARD");
            protocol.setTaskId(taskId);
            if (protocol.getVersion() == null) protocol.setVersion("v1");
            if (protocol.getSteps() == null) protocol.setSteps(Collections.emptyList());
            ObjectNode content = mapper.valueToTree(protocol);
            content.remove("taskId");
            if (task != null && task.getPublishedVersionId() != null) {
                content.put("taskVersionId", task.getPublishedVersionId().toString());
            }
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(mapper.writeValueAsBytes(canonical(content)));
            // 保留 128 位摘要，兼容既有 VARCHAR(32)。不依赖教师手动修改 version 标签。
            protocol.setVersion(HexFormat.of().formatHex(digest, 0, 16));
            return protocol;
        } catch (Exception error) {
            throw new BusinessException("bad_step_protocol", "步骤协议格式不正确，请联系教师检查任务配置");
        }
    }

    private JsonNode canonical(JsonNode node) {
        if (node.isObject()) {
            var fields = new TreeMap<String, JsonNode>();
            node.fields().forEachRemaining(entry -> fields.put(entry.getKey(), canonical(entry.getValue())));
            return mapper.createObjectNode().setAll(fields);
        }
        if (node.isArray()) {
            var array = mapper.createArrayNode();
            node.forEach(value -> array.add(canonical(value)));
            return array;
        }
        return node;
    }
}
