package com.agent.training.resource.model;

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
    private final WorkflowModelCatalog catalog;

    @Override
    @GetMapping("/llm/default")
    public PlatformModelBinding defaultLlm() {
        return catalog.binding("llm");
    }

    @Override
    @GetMapping("/llm/selection/{id}")
    public PlatformModelBinding resolveLlm(@PathVariable UUID id) {
        var model = catalog.binding("llm");
        return model != null && model.id().equals(id) ? model : null;
    }

    @Override
    @GetMapping("/llm/by-name")
    public PlatformModelBinding resolveChat(@RequestParam String provider, @RequestParam String model) {
        var selected = catalog.binding("llm");
        return selected != null && selected.model().equals(model) && selected.provider().equals(provider) ? selected : null;
    }

    @Override
    @GetMapping("/{type}/{id}")
    public PlatformModelBinding resolve(@PathVariable String type, @PathVariable UUID id) {
        if (!Set.of("text-embedding", "rerank").contains(type)) {
            throw new BusinessException("bad_request", "知识库不支持该模型类型");
        }
        var model = catalog.binding(type);
        if (model == null || !model.id().equals(id)) throw new BusinessException("model_unavailable", "模型未开放");
        return model;
    }
}
