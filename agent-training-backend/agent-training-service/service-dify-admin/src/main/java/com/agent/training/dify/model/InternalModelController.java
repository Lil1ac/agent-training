package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/internal/models")
@RequiredArgsConstructor
public class InternalModelController implements PlatformModelClient {
    private final PlatformModelStore store;
    private final WorkflowModelCatalog catalog;

    @Override
    @GetMapping("/llm/default")
    public PlatformModelBinding defaultLlm() {
        var available = catalog.get("llm");
        var selected = available.defaultModel();
        // 只有一个可用模型且管理员尚未设置默认项时，选择它仍然明确。
        if (selected == null && available.configuredDefault() == null && available.models().size() == 1) {
            selected = available.models().get(0);
        }
        return selected == null ? null : binding(selected);
    }

    @Override
    @GetMapping("/llm/selection/{id}")
    public PlatformModelBinding resolveLlm(@PathVariable UUID id) {
        var resolved = store.availableLlm(id);
        return resolved == null ? null : new PlatformModelBinding(resolved.id(), "llm",
                resolved.provider(), resolved.model(), resolved.revision());
    }

    private static PlatformModelBinding binding(WorkflowModelCatalog.Model model) {
        return new PlatformModelBinding(UUID.fromString(model.id()), "llm", model.provider(), model.model());
    }

    @Override
    @GetMapping("/{type}/{id}")
    public PlatformModelBinding resolve(@PathVariable String type, @PathVariable UUID id) {
        if (!Set.of("text-embedding", "rerank").contains(type)) {
            throw new BusinessException("bad_request", "知识库不支持该模型类型");
        }
        return store.models(type).stream().filter(m -> m.id().equals(id) && m.available())
                .map(m -> new PlatformModelBinding(m.id(), type, m.provider(), m.definition().path("model").asText()))
                .findFirst().orElseThrow(() -> new BusinessException("model_unavailable", "请选择平台目录中可用的模型"));
    }
}
