package com.agent.training.task.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 后台试评的内部契约。图和所有用例都由 Task 从受理时的草稿快照读取。 */
public final class PracticeTrial {
    private PracticeTrial() {}

    public record Request(UUID teacherId, Map<String, Object> graph, GenericGradingConfig config, int index) {}
    public record Probe(String code, String name, String status, String reason) {}
    public record Answer(JsonNode result, List<Probe> probes) {}
}
