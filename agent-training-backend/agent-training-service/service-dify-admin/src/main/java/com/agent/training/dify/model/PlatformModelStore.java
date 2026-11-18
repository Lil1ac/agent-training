package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** 配置变更在本地事务提交；同步租约和版本防止多实例、旧响应覆盖新配置。 */
@Repository
@RequiredArgsConstructor
public class PlatformModelStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public record Provider(UUID id, String provider, JsonNode definition, long revision, long syncedRevision,
                           String syncStatus, String syncError, OffsetDateTime syncedAt) {}
    public record Credential(UUID id, UUID providerId, String name, String modelType, String modelName,
                             @JsonIgnore String encryptedCredentials, boolean active, boolean deleted) {
        @Override public String toString() { return "Credential[id=" + id + "]"; }
    }
    public record CredentialSummary(UUID id, String name, String modelType, String modelName, boolean active) {}
    public record StoredModel(UUID id, String provider, JsonNode providerDefinition, JsonNode definition,
                              boolean managed, boolean available) {}
    public record LlmSelection(UUID id, String provider, String model, Long revision) {}
    public record SyncWork(Provider provider, UUID lease, List<Credential> credentials) {}

    public List<Provider> providers() {
        return jdbc.query("SELECT * FROM platform_model_provider ORDER BY provider", this::providerRow);
    }

    public Provider provider(UUID id) {
        return jdbc.query("SELECT * FROM platform_model_provider WHERE id = ?", this::providerRow, id)
                .stream().findFirst().orElseThrow(() -> new BusinessException("not_found", "模型供应商不存在"));
    }

    public List<Credential> credentials(UUID providerId) {
        return jdbc.query("SELECT * FROM platform_model_credential WHERE provider_id = ? ORDER BY created_at, id",
                (rs, row) -> new Credential(rs.getObject("id", UUID.class), providerId, rs.getString("name"),
                        rs.getString("model_type"), rs.getString("model_name"), rs.getString("encrypted_credentials"),
                        rs.getBoolean("active"), rs.getBoolean("deleted")), providerId);
    }

    public List<CredentialSummary> credentialSummaries(UUID providerId) {
        // 管理页面连密文都不读取；只有同步任务需要加载和解密完整凭据。
        return jdbc.query("""
                SELECT id, name, model_type, model_name, active FROM platform_model_credential
                WHERE provider_id = ? AND NOT deleted ORDER BY created_at, id
                """, (rs, row) -> new CredentialSummary(rs.getObject("id", UUID.class), rs.getString("name"),
                rs.getString("model_type"), rs.getString("model_name"), rs.getBoolean("active")), providerId);
    }

    public List<StoredModel> models(String type) {
        return jdbc.query("""
                SELECT m.*, p.provider, p.definition AS provider_definition
                FROM platform_workflow_model m JOIN platform_model_provider p ON p.id = m.provider_id
                WHERE m.model_type = ? ORDER BY p.provider, m.model
                """, (rs, row) -> new StoredModel(rs.getObject("id", UUID.class), rs.getString("provider"),
                parse(rs.getString("provider_definition")), parse(rs.getString("definition")),
                rs.getBoolean("managed"), rs.getBoolean("available")), type);
    }

    public LlmSelection availableLlm(UUID id) {
        return jdbc.query("""
                SELECT m.id, p.provider, m.model, CASE
                    WHEN p.revision=p.synced_revision AND p.sync_status IN ('UNMANAGED','SYNCED') THEN p.synced_revision
                END
                FROM platform_workflow_model m JOIN platform_model_provider p ON p.id=m.provider_id
                WHERE m.id=? AND m.available AND m.model_type='llm'
                  AND m.definition->'model_properties'->>'mode'='chat'
                """, (rs, row) -> new LlmSelection(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getString(3), rs.getObject(4, Long.class)), id).stream().findFirst().orElse(null);
    }

    @Transactional
    public void importDefinitions(JsonNode entries) {
        for (JsonNode entry : entries) {
            // 仅保存插件公开定义；运行端的凭据值不会进入此表。
            var definition = entry.deepCopy();
            ((com.fasterxml.jackson.databind.node.ObjectNode) definition).remove("models");
            UUID id = jdbc.queryForObject("""
                    INSERT INTO platform_model_provider (id, provider, definition) VALUES (?, ?, ?::jsonb)
                    ON CONFLICT (provider) DO UPDATE SET definition = EXCLUDED.definition
                    RETURNING id
                    """, UUID.class, UUID.randomUUID(), entry.path("provider").asText(), definition.toString());
            importModels(id, entry.path("models"));
        }
    }

    private void importModels(UUID providerId, JsonNode models) {
        jdbc.update("UPDATE platform_workflow_model SET available = FALSE WHERE provider_id = ?", providerId);
        for (JsonNode model : models) {
            jdbc.update("""
                    INSERT INTO platform_workflow_model (id, provider_id, model_type, model, definition, available)
                    VALUES (?, ?, ?, ?, ?::jsonb, TRUE)
                    ON CONFLICT (provider_id, model_type, model) DO UPDATE
                    SET definition = EXCLUDED.definition, available = TRUE
                    """, UUID.randomUUID(), providerId, model.path("model_type").asText(),
                    model.path("model").asText(), model.toString());
        }
    }

    @Transactional
    public void save(UUID providerId, UUID id, String name, String modelType, String modelName, String encrypted,
                     boolean update) {
        lockProvider(providerId);
        List<Credential> current = credentials(providerId);
        if (update && current.stream().noneMatch(c -> c.id().equals(id) && !c.deleted())) {
            throw new BusinessException("not_found", "模型凭据不存在");
        }
        if (current.stream().anyMatch(c -> !c.deleted() && !c.id().equals(id) && c.name().equals(name)
                && c.modelType().equals(modelType) && c.modelName().equals(modelName))) {
            throw new BusinessException("bad_request", "该模型范围内已存在同名凭据");
        }
        if (!update && current.stream().filter(c -> !c.deleted()).count() >= 20) {
            throw new BusinessException("bad_request", "每个供应商最多保存 20 条凭据");
        }
        if (update) {
            jdbc.update("UPDATE platform_model_credential SET name = ?, encrypted_credentials = COALESCE(?, encrypted_credentials) WHERE id = ?",
                    name, encrypted, id);
        } else {
            boolean active = current.stream().noneMatch(c -> !c.deleted() && c.active()
                    && c.modelType().equals(modelType) && c.modelName().equals(modelName));
            jdbc.update("""
                    INSERT INTO platform_model_credential
                    (id, provider_id, name, model_type, model_name, encrypted_credentials, active)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, id, providerId, name, modelType, modelName, encrypted, active);
        }
        if (!modelName.isEmpty()) {
            var definition = json.createObjectNode().put("model", modelName).put("model_type", modelType);
            definition.putObject("label").put("en_US", modelName);
            definition.putObject("model_properties").put("mode", "llm".equals(modelType) ? "chat" : "");
            jdbc.update("""
                    INSERT INTO platform_workflow_model (id, provider_id, model_type, model, definition, managed)
                    VALUES (?, ?, ?, ?, ?::jsonb, TRUE)
                    ON CONFLICT (provider_id, model_type, model) DO UPDATE SET managed = TRUE
                    """, UUID.randomUUID(), providerId, modelType, modelName, definition.toString());
        }
        dirty(providerId);
    }

    @Transactional
    public void activate(UUID providerId, UUID credentialId) {
        lockProvider(providerId);
        Credential selected = requiredCredential(providerId, credentialId);
        jdbc.update("""
                UPDATE platform_model_credential SET active = FALSE
                WHERE provider_id = ? AND model_type = ? AND model_name = ? AND active
                """, providerId, selected.modelType(), selected.modelName());
        jdbc.update("UPDATE platform_model_credential SET active = TRUE WHERE id = ?", credentialId);
        dirty(providerId);
    }

    @Transactional
    public void delete(UUID providerId, UUID credentialId) {
        lockProvider(providerId);
        Credential selected = requiredCredential(providerId, credentialId);
        // 保留墓碑供运行副本重试删除；原凭据密文立即清除。
        jdbc.update("""
                UPDATE platform_model_credential SET deleted = TRUE, active = FALSE, encrypted_credentials = NULL WHERE id = ?
                """, credentialId);
        if (selected.active()) {
            credentials(providerId).stream().filter(c -> !c.deleted() && c.modelType().equals(selected.modelType())
                    && c.modelName().equals(selected.modelName())).findFirst().ifPresent(c ->
                    jdbc.update("UPDATE platform_model_credential SET active = TRUE WHERE id = ?", c.id()));
        }
        dirty(providerId);
    }

    public Credential requiredCredential(UUID providerId, UUID id) {
        return credentials(providerId).stream().filter(c -> c.id().equals(id) && !c.deleted()).findFirst()
                .orElseThrow(() -> new BusinessException("not_found", "模型凭据不存在"));
    }

    @Transactional
    public void retry(UUID id) {
        lockProvider(id);
        if (credentials(id).isEmpty()) throw new BusinessException("bad_request", "请先在平台录入凭据");
        dirty(id);
    }

    private void dirty(UUID id) {
        jdbc.update("""
                UPDATE platform_model_provider SET revision = revision + 1, sync_status = 'PENDING',
                sync_error = NULL, retry_after = NULL, updated_at = now() WHERE id = ?
                """, id);
    }

    private void lockProvider(UUID id) {
        if (jdbc.queryForList("SELECT id FROM platform_model_provider WHERE id = ? FOR UPDATE", id).isEmpty()) {
            throw new BusinessException("not_found", "模型供应商不存在");
        }
    }

    @Transactional
    public SyncWork claim() {
        List<Provider> ready = jdbc.query("""
                SELECT * FROM platform_model_provider
                WHERE sync_status IN ('PENDING', 'FAILED')
                  AND (lease_until IS NULL OR lease_until < now())
                  AND (retry_after IS NULL OR retry_after <= now())
                ORDER BY updated_at FOR UPDATE SKIP LOCKED LIMIT 1
                """, this::providerRow);
        if (ready.isEmpty()) return null;
        Provider provider = ready.get(0);
        UUID lease = UUID.randomUUID();
        jdbc.update("UPDATE platform_model_provider SET lease_id = ?, lease_until = now() + interval '6 minutes' WHERE id = ?",
                lease, provider.id());
        return new SyncWork(provider, lease, credentials(provider.id()));
    }

    @Transactional
    public void finish(SyncWork work, JsonNode models, String error) {
        lockProvider(work.provider().id());
        int changed = jdbc.update("""
                UPDATE platform_model_provider SET sync_status = ?, sync_error = ?,
                synced_revision = CASE WHEN ?::text IS NULL THEN revision ELSE synced_revision END,
                synced_at = CASE WHEN ?::text IS NULL THEN now() ELSE synced_at END,
                retry_after = CASE WHEN ?::text IS NULL THEN NULL ELSE now() + interval '60 seconds' END
                WHERE id = ? AND revision = ? AND lease_id = ?
                """, error == null ? "SYNCED" : "FAILED", error, error, error, error,
                work.provider().id(), work.provider().revision(), work.lease());
        if (changed == 1 && error == null) importModels(work.provider().id(), models);
        jdbc.update("UPDATE platform_model_provider SET lease_id = NULL, lease_until = NULL WHERE id = ? AND lease_id = ?",
                work.provider().id(), work.lease());
    }

    private Provider providerRow(ResultSet rs, int row) throws SQLException {
        return new Provider(rs.getObject("id", UUID.class), rs.getString("provider"), parse(rs.getString("definition")),
                rs.getLong("revision"), rs.getLong("synced_revision"), rs.getString("sync_status"),
                rs.getString("sync_error"), rs.getObject("synced_at", OffsetDateTime.class));
    }

    private JsonNode parse(String value) {
        try { return json.readTree(value); }
        catch (Exception ex) { throw new IllegalStateException("模型定义数据格式错误"); }
    }
}
