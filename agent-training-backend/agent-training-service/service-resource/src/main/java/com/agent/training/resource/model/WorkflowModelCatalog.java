package com.agent.training.resource.model;

import com.agent.training.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import com.agent.training.resource.nativeflow.DirectModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import java.util.List;

@Service
@RequiredArgsConstructor
public class WorkflowModelCatalog {
    private final DirectModelClient direct;

    PlatformModelBinding binding(String type) {
        validateType(type);
        return direct.binding(type);
    }

    public Catalog get(String type) {
        var spec = binding(type);
        if (spec == null) return new Catalog(List.of(), null, null);
        var item = new Model(spec.provider(), "平台直连", spec.model(), spec.model(),
                "llm".equals(type) ? "chat" : "", spec.id().toString());
        return new Catalog(List.of(item), item, new Selection(item.provider(), item.model()));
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
