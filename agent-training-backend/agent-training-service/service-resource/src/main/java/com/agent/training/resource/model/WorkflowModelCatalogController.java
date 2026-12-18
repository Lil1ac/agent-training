package com.agent.training.resource.model;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/models/catalog")
@RequiredArgsConstructor
public class WorkflowModelCatalogController {
    private final WorkflowModelCatalog catalog;

    @GetMapping("/{type}")
    public WorkflowModelCatalog.Catalog get(@PathVariable("type") String type) {
        return catalog.get(type);
    }
}
