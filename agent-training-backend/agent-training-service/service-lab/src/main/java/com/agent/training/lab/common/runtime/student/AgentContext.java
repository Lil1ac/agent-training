package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.workflow.plan.WorkflowPlan.Agent;
import com.agent.training.lab.common.runtime.NodeCapabilities.Message;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 只投影发给模型的消息，不覆盖日志中的完整动作与观察。预算单位是消息正文的 UTF-8 字节。 */
final class AgentContext {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final int PAGE = 256;
    private static final String READ_INSTRUCTIONS = """

            如需查看带 preview 的观察原文，输出一个对象，仅包含 type、step、offset 三个字段。
            type 为 read_observation，step 取该预览的整数步号，offset 为从 0 开始的字符位置。
            每次最多读取 %d 个字符。已有所需内容时直接给出 final。
            """.formatted(PAGE);

    record Projection(List<Message> messages, List<Integer> compressed, int fullBytes, int bytes, int pairs) {
        ObjectNode metadata() {
            var out = JSON.objectNode().put("bytes", bytes).put("full_bytes", fullBytes).put("history_turns", pairs);
            var steps = out.putArray("compressed_steps");
            compressed.forEach(steps::add);
            return out;
        }
    }

    static Projection project(Agent agent, String system, String goal, List<Conversation.Pair> chat,
                              List<String> history, Map<String, JsonNode> values, boolean last) {
        var messages = new ArrayList<>(List.of(new Message("system", system), new Message("user", goal)));
        for (int i = 0; i < history.size(); i += 2) {
            messages.add(new Message("assistant", values.get(history.get(i)).get("action").toString()));
            // 末轮在最后一份数据之后重申输出约束，减少小模型模仿上一条工具动作的情况。
            messages.add(observation(values.get(history.get(i + 1)), last && i + 2 == history.size()));
        }
        int full = bytes(messages);
        int current = full;
        var compressed = new ArrayList<Integer>();
        var tailHints = new ArrayList<String>();
        // 先省去冗长的参数，再从旧到新压缩观察。刚刚回读的切片必须完整呈现给下一轮。
        for (int i = 0; current > agent.contextBytes() && i < history.size(); i += 2) {
            var action = values.get(history.get(i)).get("action");
            if (!"tool".equals(action.path("type").asText())) continue;
            var shortAction = JSON.objectNode().put("type", "tool").put("name", action.get("name").textValue())
                    .put("step", i / 2 + 1);
            current -= shorten(messages, i + 2, new Message("assistant", shortAction.toString()));
        }
        for (int i = 0; current > agent.contextBytes() && i < history.size(); i += 2) {
            JsonNode value = values.get(history.get(i + 1));
            if (!value.has("result")) {
                if (i + 2 != history.size()) {
                    current -= shorten(messages, i + 3, observation(JSON.objectNode()
                            .put("read_step", value.path("read_step").asInt())
                            .put("offset", value.path("offset").asInt()), false));
                }
                continue;
            }
            String source = source(value);
            int step = i / 2 + 1;
            int length = source.codePointCount(0, source.length());
            var summary = JSON.objectNode().put("step", step).put("name", value.path("name").asText())
                    .put("length", length).put("preview", source.substring(0, source.offsetByCodePoints(0, Math.min(48, length))));
            int saved = shorten(messages, i + 3, observation(summary, last && i + 2 == history.size()));
            if (saved > 0) {
                // 首轮、已给出原文和末轮均不能回读。只在动作可用时展示规则，并计入同一输入预算。
                if (compressed.isEmpty() && !last) {
                    messages.set(0, new Message("system", system + READ_INSTRUCTIONS));
                    current += READ_INSTRUCTIONS.getBytes(StandardCharsets.UTF_8).length;
                }
                compressed.add(step);
                if (!last) {
                    int offset = Math.max(0, length - PAGE);
                    // 只给出平台计算的坐标，不把外部返回的正文拼进系统指令。
                    var tail = JSON.objectNode().put("type", "read_observation").put("step", step).put("offset", offset);
                    if (history.stream().noneMatch(key -> tail.equals(values.get(key).get("action")))) {
                        tailHints.add("需要第 " + step + " 步末尾信息时，先输出 " + tail + " 再根据回读原文回答。\n");
                    }
                }
            }
            current -= saved;
        }
        if (current > agent.contextBytes()) throw new NodeFailure(Status.FAILED, Problem.AGENT_CONTEXT);
        // 优先提示最近的末页。可选提示不能挤掉刚读回的正文，也不能使可发送的消息变成超限。
        for (int i = tailHints.size() - 1; i >= 0; i--) {
            String hint = tailHints.get(i);
            int extra = hint.getBytes(StandardCharsets.UTF_8).length;
            if (current + extra > agent.contextBytes()) continue;
            messages.set(0, new Message("system", messages.get(0).content() + hint));
            current += extra;
        }
        var sent = Conversation.withHistory(chat, messages, agent.chat().historyTurns(), agent.contextBytes() - current);
        int actual = bytes(sent);
        return new Projection(List.copyOf(sent), List.copyOf(compressed), full + actual - current,
                actual, (sent.size() - messages.size()) / 2);
    }

    private static Message observation(JsonNode value, boolean last) {
        String close = last ? "\n请回答，最终输出为 JSON，type 是 final，text 为问题答案。" : "";
        return new Message("user", "工具观察数据\n" + value + close);
    }

    private static int bytes(List<Message> messages) {
        return messages.stream().mapToInt(AgentContext::size).sum();
    }

    private static int size(Message message) { return message.content().getBytes(StandardCharsets.UTF_8).length; }

    private static int shorten(List<Message> messages, int index, Message replacement) {
        int saved = size(messages.get(index)) - size(replacement);
        if (saved <= 0) return 0;
        messages.set(index, replacement);
        return saved;
    }

    /** 引用只接受本次决策可见的步号，不接受可猜测的 runId、节点 ID 或任意对象路径。 */
    static ObjectNode read(JsonNode action, List<String> past, Map<String, JsonNode> values) {
        int step = action.path("step").asInt();
        int offset = action.path("offset").asInt();
        if (step < 1 || step > past.size() / 2 || offset < 0) throw invalid();
        JsonNode value = values.get(past.get(2 * step - 1));
        if (value == null || !value.has("result")) throw invalid();
        String source = source(value);
        int length = source.codePointCount(0, source.length());
        if (offset >= length) throw invalid();
        int end = Math.min(length, offset + PAGE);
        var slice = JSON.objectNode().put("read_step", step).put("offset", offset)
                .put("text", source.substring(source.offsetByCodePoints(0, offset), source.offsetByCodePoints(0, end)));
        if (end < length) slice.put("next_offset", end);
        return slice;
    }

    static NodeFailure invalid() { return new NodeFailure(Status.FAILED, Problem.AGENT_READ); }

    private static String source(JsonNode value) {
        var result = value.get("result");
        if (result.isTextual()) return result.textValue();
        if (result.size() == 1 && result.path("text").isTextual()) return result.get("text").textValue();
        return ordered(result).toString();
    }

    // PostgreSQL JSONB 可能重排对象键。恢复前后必须用同一序列确定读取偏移。
    private static JsonNode ordered(JsonNode node) {
        if (node.isObject()) {
            var fields = new TreeMap<String, JsonNode>();
            node.fields().forEachRemaining(item -> fields.put(item.getKey(), ordered(item.getValue())));
            return JSON.objectNode().setAll(fields);
        }
        if (node.isArray()) {
            var items = JSON.arrayNode();
            node.forEach(item -> items.add(ordered(item)));
            return items;
        }
        return node;
    }
}
