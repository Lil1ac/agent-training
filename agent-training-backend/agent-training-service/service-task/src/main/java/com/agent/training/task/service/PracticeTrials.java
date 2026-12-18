package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.GenericGradingPreview.Completion;
import com.agent.training.task.dto.GenericGradingPreview.Receipt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

/** 按实际执行内容绑定参考图试评。客户端不能提交通过标记，旧请求也不能覆盖后发的重试。 */
final class PracticeTrials {
    private PracticeTrials() {}

    static String digest(ObjectMapper mapper, JsonNode graph, GenericGradingConfig config, GenericGradingConfig.Case item) {
        ObjectNode data = mapper.createObjectNode().put("revision", 1);
        data.set("reference", graph);
        data.set("case", mapper.valueToTree(item));
        ObjectNode settings = mapper.valueToTree(config.practice());
        // 纠正题面错字、改题号不应再次消耗模型额度。评分参数、输入和执行证据要求全部参与摘要。
        settings.remove(java.util.List.of("code", "inputFormat", "outputFormat", "hints", "solution", "solutionGraph"));
        data.set("settings", settings);
        if (config.datasetId() != null) {
            data.put("dataset", config.datasetId().toString()).put("corpus", config.datasetRevision());
        }
        if (item.checks().stream().anyMatch(rule -> rule.type() == GenericGradingConfig.CheckType.SEMANTIC)) {
            data.put("judge", String.valueOf(config.judgeModelId())).put("provider", config.judgeProvider())
                    .put("model", config.judgeModel()).put("modelRevision", config.judgeModelRevision());
        }
        try {
            // PostgreSQL JSONB 返回键顺序不固定；数组顺序（如工具序列）必须保留。
            byte[] canonical = mapper.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                    .writeValueAsBytes(mapper.convertValue(data, Object.class));
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical));
        } catch (NoSuchAlgorithmException | java.io.IOException impossible) {
            throw new IllegalStateException("无法计算试评摘要", impossible);
        }
    }

    static Receipt begin(NamedParameterJdbcTemplate db, UUID id, String key) {
        var ticket = new Receipt(key, UUID.randomUUID());
        // 只保留近期凭据，避免反复调整草稿造成无限增长。单题至多 12 例，淘汰后可重新试评。
        int changed = db.update("""
                UPDATE task_repository t SET practice_trials=COALESCE((
                    SELECT jsonb_object_agg(r.key, r.value) FROM (
                        SELECT key, value FROM jsonb_each(t.practice_trials)
                        WHERE key <> :key ORDER BY value->>'time' DESC LIMIT 47
                    ) r), '{}'::jsonb) || jsonb_build_object(CAST(:key AS text),
                        jsonb_build_object('time', clock_timestamp(), 'ticket', CAST(:ticket AS text)))
                WHERE id=:id AND deleted=0
                """, Map.of("id", id, "key", key, "ticket", ticket.attempt().toString()));
        if (changed != 1) throw new BusinessException(409, "题目已失效，请重新打开题目");
        return ticket;
    }

    static void finish(NamedParameterJdbcTemplate db, UUID id, Completion result) {
        var ticket = result.receipt();
        // 回执仅消费一次。取消、出错或无回执时，不沿用本条此前的成功状态。
        int changed = db.update("""
                UPDATE task_repository SET practice_trials=jsonb_set(practice_trials, ARRAY[CAST(:key AS text)],
                    jsonb_build_object('passed', CAST(:ok AS boolean), 'time', clock_timestamp()))
                WHERE id=:id AND deleted=0 AND practice_trials->:key->>'ticket'=:ticket
                """, Map.of("id", id, "key", ticket.digest(), "ticket", ticket.attempt().toString(), "ok", result.passed()));
        if (changed != 1) throw new BusinessException(409, "该条试评已被更新，请核对最新结果");
    }

    static void requirePassed(NamedParameterJdbcTemplate db, ObjectMapper mapper, UUID id, JsonNode graph,
                              GenericGradingConfig config) {
        var passed = db.queryForList("""
                SELECT key FROM task_repository t, LATERAL jsonb_each(t.practice_trials) result
                WHERE t.id=:id AND result.value->>'passed'='true'
                """, Map.of("id", id), String.class);
        var missing = new ArrayList<String>();
        for (var test : config.cases()) {
            if (!passed.contains(digest(mapper, graph, config, test))) missing.add(test.name());
        }
        if (!missing.isEmpty()) {
            throw new BusinessException(409, "参考图尚未通过当前版本的全部用例。请在“预览与发布”中试评并通过后再发布。待核对用例为 "
                    + String.join("、", missing));
        }
    }
}
