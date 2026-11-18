package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PlatformModelRegistry {
    private static final Set<String> TYPES = Set.of("llm", "rerank", "text-embedding", "tts", "speech2text");
    private final PlatformModelStore store;
    private final ModelCredentialCipher cipher;
    private final DifyModelRuntimeClient runtime;
    private final ObjectMapper json;

    public record ProviderView(PlatformModelStore.Provider configuration, List<PlatformModelStore.CredentialSummary> credentials) {}
    public record Settings(boolean encryptionReady, List<ProviderView> providers) {}

    public Settings list() {
        return new Settings(cipher.configured(), store.providers().stream()
                .map(p -> new ProviderView(p, store.credentialSummaries(p.id()))).toList());
    }

    /** 显式发现插件和模型能力；普通页面读取不再依赖 Dify 在线。 */
    public void discover() {
        JsonNode discovered;
        try {
            discovered = runtime.discover();
            if (discovered == null || !discovered.path("providers").isArray()) throw new IllegalStateException();
        } catch (RuntimeException ex) {
            throw new BusinessException("model_discovery_failed", "无法更新供应商定义，平台已有配置已保留，请检查 Dify 扩展版本和连接");
        }
        ArrayNode definitions = json.createArrayNode();
        for (JsonNode entry : discovered.path("providers")) {
            if (!entry.path("provider").isTextual() || !entry.path("models").isArray()) {
                throw new BusinessException("model_discovery_failed", "运行端返回的模型定义不完整");
            }
            ObjectNode safe = definitions.addObject();
            for (String field : List.of("provider", "label", "supported_model_types", "provider_credential_schema",
                    "model_credential_schema", "legacyCredentialCount")) {
                if (entry.has(field)) safe.set(field, entry.get(field).deepCopy());
            }
            safe.set("models", safeModels(entry.path("models")));
        }
        store.importDefinitions(definitions);
    }

    public UUID save(UUID providerId, UUID credentialId, JsonNode request) {
        var provider = store.provider(providerId);
        boolean update = credentialId != null;
        var previous = update ? store.requiredCredential(providerId, credentialId) : null;
        UUID id = update ? credentialId : UUID.randomUUID();
        String name = text(request, "name", 30);
        if (name.isBlank()) throw new BusinessException("bad_request", "请填写凭据名称");
        String modelType = previous != null ? previous.modelType() : text(request, "modelType", 24);
        String modelName = previous != null ? previous.modelName() : text(request, "modelName", 255);
        if (modelType.isEmpty() != modelName.isEmpty() || (!modelType.isEmpty() && !TYPES.contains(modelType))) {
            throw new BusinessException("bad_request", "请选择模型类型并填写模型名称");
        }
        if (!modelType.isEmpty()) {
            boolean supported = false;
            for (JsonNode type : provider.definition().path("supported_model_types")) supported |= modelType.equals(type.asText());
            if (!supported) throw new BusinessException("bad_request", "该供应商不支持此模型类型");
        }
        String encrypted;
        JsonNode credentials = request.get("credentials");
        if (update && (credentials == null || credentials.isNull())) {
            // 仅改名时让事务内保留最新密文，避免并发的密钥更新被旧读取覆盖。
            encrypted = null;
        } else {
            JsonNode fields = provider.definition().path(modelType.isEmpty()
                    ? "provider_credential_schema" : "model_credential_schema").path("credential_form_schemas");
            validateCredentials(fields, credentials);
            encrypted = cipher.encrypt(id, credentials.toString());
        }
        store.save(providerId, id, name, modelType, modelName, encrypted, update);
        return id;
    }

    public void activate(UUID providerId, UUID credentialId) { store.activate(providerId, credentialId); }
    public void delete(UUID providerId, UUID credentialId) { store.delete(providerId, credentialId); }
    public void retry(UUID providerId) { store.retry(providerId); }

    static ArrayNode safeModels(JsonNode source) {
        ArrayNode result = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
        if (!source.isArray()) throw new IllegalArgumentException("Missing model definitions");
        for (JsonNode model : source) {
            if (model.path("model").asText().isBlank() || !TYPES.contains(model.path("model_type").asText())) continue;
            ObjectNode safe = result.addObject();
            for (String field : List.of("model", "model_type", "label", "model_properties", "features")) {
                if (model.has(field)) safe.set(field, model.get(field).deepCopy());
            }
        }
        return result;
    }

    private static void validateCredentials(JsonNode fields, JsonNode credentials) {
        if (!fields.isArray() || fields.isEmpty() || credentials == null || !credentials.isObject()
                || credentials.isEmpty() || credentials.toString().length() > 65536) {
            throw new BusinessException("bad_request", "请填写当前供应商要求的凭据字段");
        }
        Set<String> allowed = new HashSet<>();
        for (JsonNode field : fields) {
            String variable = field.path("variable").asText();
            allowed.add(variable);
            boolean visible = true;
            for (JsonNode condition : field.path("show_on")) {
                visible &= credentials.path(condition.path("variable").asText()).asText().equals(condition.path("value").asText());
            }
            if (visible && field.path("required").asBoolean() && credentials.path(variable).asText().isBlank()) {
                throw new BusinessException("bad_request", "请填写所有必填凭据字段");
            }
        }
        credentials.fields().forEachRemaining(entry -> {
            if (!allowed.contains(entry.getKey()) || !(entry.getValue().isTextual() || entry.getValue().isBoolean())) {
                throw new BusinessException("bad_request", "凭据包含不支持的字段或值类型");
            }
        });
    }

    private static String text(JsonNode value, String key, int max) {
        JsonNode node = value == null ? null : value.get(key);
        if (node == null || node.isNull()) return "";
        if (!node.isTextual() || node.asText().trim().length() > max) {
            throw new BusinessException("bad_request", "模型配置字段格式不正确");
        }
        return node.asText().trim();
    }
}
