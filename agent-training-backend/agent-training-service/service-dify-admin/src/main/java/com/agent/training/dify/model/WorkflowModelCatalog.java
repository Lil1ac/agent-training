package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.dify.mapper.WorkflowModelDefaultMapper;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class WorkflowModelCatalog {
    private final PlatformModelStore store;
    private final WorkflowModelDefaultMapper defaults;

    public Catalog get(String type) {
        validateType(type);
        // 目录由平台持久化，Dify 离线时仍可读取；available 表示最近一次同步结果。
        List<Model> models = store.models(type).stream().filter(PlatformModelStore.StoredModel::available)
                .filter(m -> !"llm".equals(type) || "chat".equals(m.definition().path("model_properties").path("mode").asText()))
                .map(m -> new Model(m.provider(), label(m.providerDefinition().path("label"), m.provider()),
                        m.definition().path("model").asText(), label(m.definition().path("label"), m.definition().path("model").asText()),
                        m.definition().path("model_properties").path("mode").asText(), m.id().toString())).toList();
        Selection selected = defaults.get(type);
        Model selectedModel = selected == null ? null : models.stream().filter(m -> m.provider().equals(selected.provider())
                && m.model().equals(selected.model())).findFirst().orElse(null);
        return new Catalog(models, selectedModel, selected);
    }

    public void setDefault(String type, Selection selection) {
        if ("text-embedding".equals(type)) throw new BusinessException("bad_request", "请在知识库设置中选择 Embedding 模型");
        Catalog catalog = get(type);
        if (selection == null || catalog.models().stream().noneMatch(model ->
                model.provider().equals(selection.provider()) && model.model().equals(selection.model()))) {
            throw new BusinessException("bad_request", "请选择平台目录中已同步的模型");
        }
        defaults.upsert(type, selection.provider(), selection.model());
    }

    private static String label(JsonNode label, String fallback) {
        return label.path("zh_Hans").asText(label.path("en_US").asText(fallback));
    }

    private static void validateType(String type) {
        if (!"llm".equals(type) && !"rerank".equals(type) && !"text-embedding".equals(type)) {
            throw new BusinessException("bad_request", "不支持的模型类型");
        }
    }

    public record Selection(String provider, String model) {}

    public record Model(String provider, String providerLabel, String model, String label, String mode, String id) {}

    public record Catalog(List<Model> models, Model defaultModel, Selection configuredDefault) {}
}
