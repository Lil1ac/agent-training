package com.agent.training.lab.common.runtime.student;

import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/** 仅供同一用例内判分。可计分的操作必须有成功的观察，不能从 Agent 最终回答反推。 */
public record AgentEvidence(List<Call> calls, Long totalTokens, int decisions) {
    public record Call(String name, JsonNode arguments, JsonNode result) {}

    public static AgentEvidence from(WorkflowDag.Result run, String id) {
        var agent = run.output(id);
        if (agent == null) return new AgentEvidence(List.of(), null, 0);
        var calls = new ArrayList<Call>();
        int count = agent.path("steps").asInt();
        Long tokens = 0L;
        for (int turn = 1; turn <= count; turn++) {
            var decision = run.output(id + ":model:" + turn);
            var request = decision.path("action");
            var input = decision.at("/usage/prompt_tokens");
            var output = decision.at("/usage/completion_tokens");
            if (!input.canConvertToLong() || !output.canConvertToLong() || input.asLong() < 0 || output.asLong() < 0) {
                tokens = null;
            } else if (tokens != null) {
                tokens = Math.addExact(tokens, Math.addExact(input.asLong(), output.asLong()));
            }
            if (!"tool".equals(request.path("type").asText())) continue;
            var observed = run.output(id + ":tool:" + turn);
            if (observed == null || !request.path("name").equals(observed.path("name")) || !observed.has("result")) {
                throw new IllegalStateException("缺少已确认的工具观察");
            }
            calls.add(new Call(observed.path("name").asText(), request.path("arguments"), observed.path("result")));
        }
        return new AgentEvidence(List.copyOf(calls), tokens, count);
    }
}
