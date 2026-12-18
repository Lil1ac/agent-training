package com.agent.training.resource.knowledge;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 配置是主数据；generation 用于隔离重建前后的文件、文档和异步删除任务。 */
@Repository
@RequiredArgsConstructor
public class KnowledgeConfigurationStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public record Configuration(String datasetId, JsonNode value, long generation, boolean rebuilding) {}

    public Configuration get(String datasetId) { return read(datasetId, false); }
    public Configuration lock(String datasetId) { return read(datasetId, true); }

    private Configuration read(String id, boolean lock) {
        return jdbc.query("SELECT * FROM knowledge_dataset_configuration WHERE dataset_id=?" + (lock ? " FOR UPDATE" : ""),
                (rs, row) -> {
                    try { return new Configuration(id, json.readTree(rs.getString("configuration")), rs.getLong("generation"), rs.getBoolean("rebuilding")); }
                    catch (java.io.IOException ex) { throw new java.sql.SQLException("Invalid knowledge configuration", ex); }
                }, id).stream().findFirst().orElseThrow(() -> new BusinessException(404, "未找到平台知识库，请创建新资料集"));
    }

    public void create(String id, JsonNode configuration) {
        jdbc.update("INSERT INTO knowledge_dataset_configuration(dataset_id,configuration) VALUES (?,?::jsonb)", id, configuration.toString());
    }

    public long rebuild(Configuration previous, JsonNode configuration) {
        long next = Math.addExact(previous.generation(), 1);
        jdbc.update("UPDATE knowledge_dataset_configuration SET configuration=?::jsonb,generation=?,rebuilding=true,updated_at=now() WHERE dataset_id=?",
                configuration.toString(), next, previous.datasetId());
        return next;
    }
}
