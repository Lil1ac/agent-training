package com.agent.training.lab.core.validation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.client.KnowledgeAccessClient;
import com.agent.training.dify.dto.KnowledgeAccessRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/** 图执行前统一检查知识资源，避免只过滤下拉列表却允许任意 dataset_id 执行。 */
@Component
@RequiredArgsConstructor
public class WorkflowResourceAuthorization {
    private final KnowledgeAccessClient knowledge;

    public void authorize(UUID userId, Map<String, Object> graph) {
        Set<String> ids = new LinkedHashSet<>();
        collect(graph, ids);
        if (!ids.isEmpty()) {
            var result = knowledge.authorize(new KnowledgeAccessRequest(userId, List.copyOf(ids)));
            if (result != null && result.getCode() != 200) {
                // 保留业务错误码，使 SSE 和普通执行都能明确提示正在重建。
                if (result.getError() != null) throw new BusinessException(result.getError().getCode(), result.getError().getMessage());
                throw new BusinessException(result.getCode(), result.getMessage());
            }
            // 只有显式确认才允许进入运行队列；空响应也不能被当作授权成功。
            if (result == null || !Boolean.TRUE.equals(result.getData())) {
                throw new BusinessException("knowledge_not_ready", "知识库未确认可检索，请等待同步或重建完成");
            }
        }
    }

    private void collect(Object value, Set<String> ids) {
        if (value instanceof Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                if ("dataset_ids".equals(entry.getKey()) || "dataset_id".equals(entry.getKey())) {
                    collectIds(entry.getValue(), ids);
                } else {
                    collect(entry.getValue(), ids);
                }
            }
        } else if (value instanceof List<?> list) {
            list.forEach(item -> collect(item, ids));
        }
    }

    private void collectIds(Object value, Set<String> ids) {
        if (value instanceof List<?> list) {
            list.forEach(item -> collectIds(item, ids));
        } else if (value instanceof String id && !id.isBlank()) {
            // 动态资源 ID 无法在准入阶段验证，不能把它带入共享 Dify 工作区执行。
            try {
                UUID.fromString(id);
            } catch (IllegalArgumentException ex) {
                throw new BusinessException(403, "知识库引用必须是可授权的固定 ID");
            }
            ids.add(id);
            if (ids.size() > 500) throw new BusinessException("bad_request", "知识库引用数量过多");
        } else if (value != null) {
            throw new BusinessException(403, "无法验证知识库引用权限");
        }
    }
}
