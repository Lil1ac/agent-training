package com.agent.training.lab.core.controller;

import com.agent.training.lab.common.runtime.student.McpToolRegistry;
import com.agent.training.lab.common.runtime.student.HttpNodeRegistry;
import com.agent.training.lab.common.runtime.student.CodeSandbox;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 画布只需要名称和参数签名，不返回部署地址、认证头或提供方密钥。 */
@RequiredArgsConstructor
@RestController
public class WorkflowCapabilitiesController {
    private final HttpNodeRegistry endpoints;
    private final CodeSandbox sandbox;
    private final McpToolRegistry catalog;

    public record Tool(String name, String description, Map<String, String> inputs, Map<String, String> outputs) {}
    public record Catalog(List<Tool> tools, List<HttpNodeRegistry.Description> endpoints,
                          List<String> scriptLanguages) {}

    @GetMapping("/api/lab/workflow/capabilities")
    public Catalog capabilities() {
        var tools = catalog.list().stream().map(tool -> {
            var inputs = new TreeMap<String, String>();
            var outputs = new TreeMap<String, String>();
            tool.inputs().forEach((name, kind) -> inputs.put(name, kind.wire()));
            tool.outputs().forEach((name, kind) -> outputs.put(name, kind.wire()));
            return new Tool(tool.name(), tool.description(), inputs, outputs);
        }).toList();
        return new Catalog(tools, endpoints.descriptions(), sandbox.languages());
    }
}
