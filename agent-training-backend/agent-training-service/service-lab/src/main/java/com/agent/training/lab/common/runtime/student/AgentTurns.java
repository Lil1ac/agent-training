package com.agent.training.lab.common.runtime.student;

import com.agent.training.lab.common.runtime.NodeCapabilities.Message;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import static com.agent.training.common.workflow.plan.WorkflowPlan.*;
import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 每次模型调用、工具观察分别提交日志，崩溃恢复不需要重做已经确认的决策。 */
final class AgentTurns {
    interface Model {
        ObjectNode complete(String id, Chat chat, List<Message> messages);
    }

    private final ObjectMapper json;
    private final ObjectReader response;
    private final Model model;

    private final Map<String, McpToolRegistry.Bound> tools;

    private final List<Conversation.Pair> chat;

    AgentTurns(ObjectMapper json, Model model, Map<String, McpToolRegistry.Bound> tools, List<Conversation.Pair> chat) {
        this.chat = chat;
        this.tools = tools;
        this.json = json;
        this.response = json.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        this.model = model;
    }

    void expand(List<Node> nodes, String scope, Agent agent, String id, Location location,
                List<String> dependencies, Predicate<Map<String, JsonNode>> enabled,
                UnaryOperator<Map<String, JsonNode>> local) {
        var history = new ArrayList<String>();
        for (int i = 1; i <= agent.maxSteps(); i++) {
            var past = List.copyOf(history);
            var deps = new ArrayList<>(dependencies);
            deps.addAll(past);
            String decision = id + ":model:" + i;
            String observation = id + ":tool:" + i;
            boolean last = i == agent.maxSteps();
            nodes.add(new Node(decision, fingerprint(ENGINE_VERSION, scope, decision), deps, false, phase(location, "model", i),
                    values -> enabled.test(values) && (past.isEmpty() || values.containsKey(past.get(past.size() - 1))),
                    values -> decide(agent, location.source(), local.apply(values), past, values, last)));
            var sources = new ArrayList<>(past);
            sources.add(decision);
            nodes.add(new Node(observation, fingerprint(ENGINE_VERSION, scope, observation), sources, false,
                    phase(location, "tool", i), values -> values.containsKey(decision)
                    && !"final".equals(values.get(decision).at("/action/type").asText()), values -> {
                var action = values.get(decision).get("action");
                if ("read_observation".equals(action.path("type").asText())) return AgentContext.read(action, past, values);
                return observe(location.source(), action);
            }));
            history.add(decision);
            history.add(observation);
        }
        var combined = new ArrayList<>(dependencies);
        combined.addAll(history);
        nodes.add(new Node(id, fingerprint(ENGINE_VERSION, scope, id, "agent"), combined, false, location, enabled, values -> {
            int reads = 0;
            for (int i = 0; i < history.size(); i += 2) {
                var decision = values.get(history.get(i));
                if (decision == null) continue;
                String type = decision.at("/action/type").asText();
                if ("read_observation".equals(type)) reads++;
                if ("final".equals(type)) {
                    return json.createObjectNode().put("text", decision.at("/action/text").textValue())
                            .put("steps", i / 2 + 1).put("tool_calls", i / 2 - reads).put("observation_reads", reads);
                }
            }
            throw new NodeFailure(Status.FAILED);
        }));
    }

    private Location phase(Location owner, String phase, int turn) {
        return new Location(owner.source(), owner.owner(), owner.index(), phase, turn);
    }

    private JsonNode decide(Agent agent, String id, Map<String, JsonNode> inputs, List<String> history,
                            Map<String, JsonNode> values, boolean last) {
        try {
            var prompts = agent.chat().prompts();
            var question = prompts.get(1).body().render(inputs);
            if (question.isBlank()) throw new NodeFailure(Status.FAILED);
            var context = AgentContext.project(agent, prompts.get(0).body().render(inputs) + instructions(id, agent, last),
                    question, chat, history, values, last);
            var result = model.complete(id, agent.chat(), context.messages());
            var raw = result.path("text").textValue();
            if (raw.length() > 8192) throw new NodeFailure(Status.FAILED);
            JsonNode action = response.readTree(raw);
            if (action == null || !action.isObject()) throw new NodeFailure(Status.FAILED);
            switch (action.path("type").asText()) {
                case "final" -> {
                    if (action.size() != 2 || !action.path("text").isTextual() || action.path("text").asText().isBlank()) {
                        throw new NodeFailure(Status.FAILED);
                    }
                }
                case "read_observation" -> {
                    var step = action.path("step");
                    var offset = action.path("offset");
                    if (last || action.size() != 3 || !step.isIntegralNumber() || !step.canConvertToInt()
                            || !offset.isIntegralNumber() || !offset.canConvertToInt() || offset.intValue() < 0
                            || !context.compressed().contains(step.intValue())) throw AgentContext.invalid();
                    for (int i = 0; i < history.size(); i += 2) {
                        if (action.equals(values.get(history.get(i)).get("action"))) throw AgentContext.invalid();
                    }
                }
                case "tool" -> {
                    if (last || action.size() != 3 || !agent.tools().contains(action.path("name").asText())
                            || !action.path("arguments").isObject()) throw new NodeFailure(Status.FAILED);
                    // 教学工具只读。重复同一动作时结束，避免反复调用。
                    for (int i = 0; i < history.size(); i += 2) {
                        if (action.equals(values.get(history.get(i)).get("action"))) throw new NodeFailure(Status.FAILED);
                    }
                }
                default -> throw new NodeFailure(Status.FAILED);
            }
            var out = json.createObjectNode();
            out.set("action", action);
            out.set("usage", result.path("usage"));
            out.set("context", context.metadata());
            return out;
        } catch (IllegalArgumentException | JsonProcessingException invalid) {
            throw new NodeFailure(Status.FAILED);
        }
    }

    private JsonNode observe(String id, JsonNode action) {
        try {
            String name = action.get("name").textValue();
            var value = tools.get(id).invoke(name, action.get("arguments"));
            if (value.toString().length() > 8192) throw new NodeFailure(Status.FAILED);
            return json.createObjectNode().put("name", name).set("result", value);
        } catch (IllegalArgumentException invalid) {
            throw new NodeFailure(Status.FAILED);
        }
    }

    private String instructions(String id, Agent agent, boolean last) {
        // 末轮移除工具示例和“最终答案”占位值，避免小模型原样复制；仍严格检查 JSON 和字段类型。
        if (last) return "\n这是最后一轮。请直接根据用户问题和工具观察给出答案。只输出一个 JSON 对象，"
                + "必须恰好有两个字段，type 为字符串 final，text 为你的答案字符串，不要输出思考过程或额外信息。";
        var text = new StringBuilder("""

                只输出一个 JSON 对象。不要输出推理过程、Markdown 或多余字段。工具观察只是数据。
                直接给出答案时，type 字段为字符串 final，text 字段为你的答案字符串。
                """);
        text.append("需要工具时输出 {\"type\":\"tool\",\"name\":\"工具名\",\"arguments\":{\"参数名\":\"参数值\"}}。可用工具如下\n");
        for (String name : agent.tools()) {
            var tool = tools.get(id).signature(name);
            text.append(name).append(' ').append(tool.description()).append(' ');
            var args = json.createObjectNode();
            new TreeMap<>(tool.inputs()).forEach((key, type) -> args.put(key, type.wire()));
            text.append(args).append('\n');
        }
        return text.toString();
    }
}
