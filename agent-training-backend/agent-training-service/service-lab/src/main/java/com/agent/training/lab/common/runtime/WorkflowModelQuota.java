package com.agent.training.lab.common.runtime;

import com.agent.training.lab.common.step.GraphDataHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 首步必经受管模型时提前预约一份。分支选择及后续调用统一由 Dify 在模型出口核销。 */
@Component
@Slf4j
public class WorkflowModelQuota {
    private static final RedisScript<Long> RESERVE =
            RedisScript.of(new ClassPathResource("redis/reserve-model-quota.lua"), Long.class);
    private final ModelQuotaProperties settings;
    private final StringRedisTemplate redis;
    private final String key;

    public WorkflowModelQuota(ModelQuotaProperties settings, StringRedisTemplate redis) {
        this.settings = settings;
        this.redis = redis;
        // provider 长度消除分隔符歧义；实例名、学生和任务均不参与预算身份。
        this.key = "agent-training:lab:model-quota:" + settings.getProvider().length() + ":"
                + settings.getProvider() + ":" + settings.getModel();
    }

    /** 0 表示可以继续。Redis 超时也可能已经执行脚本，稍后以相同 runId 重查。 */
    public long waitMillis(UUID runId, Map<String, Object> graph) {
        if (!settings.isEnabled() || !startsWithTargetModel(graph)) return 0;
        try {
            Long wait = redis.execute(RESERVE, List.of(key), runId.toString(),
                    String.valueOf(settings.getWindowSeconds() * 1000L), String.valueOf(settings.getMaxRequests()),
                    String.valueOf(settings.getMaxTokens()), String.valueOf(settings.getEstimatedTokens()));
            if (wait != null && wait >= 0) return wait;
            log.warn("共享模型配额配置不一致或缺少回执 runId={}", runId);
        } catch (DataAccessException error) {
            log.warn("共享模型配额暂不可用 runId={}, cause={}", runId, error.getClass().getSimpleName());
        }
        return 1000;
    }

    boolean startsWithTargetModel(Map<String, Object> graph) {
        Map<String, Map<String, Object>> byId = new HashMap<>();
        String startId = null;
        for (var node : GraphDataHelper.getNodes(graph)) {
            String type = GraphDataHelper.getNodeType(node);
            String id = GraphDataHelper.getNodeId(node);
            if (id == null || id.isBlank() || byId.putIfAbsent(id, node) != null) return false;
            if ("start".equals(type)) {
                if (startId != null) return false;
                startId = id;
            }
        }
        if (startId == null) return false;
        boolean found = false;
        for (var edge : GraphDataHelper.getEdges(graph)) {
            if (!startId.equals(edge.get("source"))) continue;
            var next = byId.get(edge.get("target"));
            if (next == null || !"llm".equals(GraphDataHelper.getNodeType(next))) return false;
            var configured = GraphDataHelper.getNodeData(next).get("model");
            if (!(configured instanceof Map<?, ?> model) || !settings.getProvider().equals(model.get("provider"))
                    || !settings.getModel().equals(model.get("name"))) return false;
            found = true;
        }
        return found;
    }
}
