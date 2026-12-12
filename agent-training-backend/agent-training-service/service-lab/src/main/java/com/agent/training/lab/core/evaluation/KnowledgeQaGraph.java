package com.agent.training.lab.core.evaluation;

import com.agent.training.lab.common.step.GraphDataHelper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** 正式用例只运行本题的检索问答链，拒绝额外工具、附件和外部数据源。 */
final class KnowledgeQaGraph {
    private static final List<String> TYPES = List.of("start", "knowledge-retrieval", "llm", "end");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");
    static final Set<String> MODEL_PARAMS = Set.of("temperature", "top_p", "top_k", "max_tokens",
            "presence_penalty", "frequency_penalty", "repetition_penalty", "seed");

    record Prepared(Map<String, Object> graph, String retrievalId) {}

    private KnowledgeQaGraph() {}

    static Prepared prepare(Map<String, Object> graph, UUID corpus, ObjectMapper mapper) {
        var nodes = GraphDataHelper.getNodes(graph);
        var edges = GraphDataHelper.getEdges(graph);
        require(nodes.size() == TYPES.size() && edges.size() == TYPES.size() - 1);
        Map<String, String> idByType = new HashMap<>();
        Map<String, JsonNode> dataByType = new HashMap<>();
        Set<String> ids = new HashSet<>();
        for (var node : nodes) {
            String type = GraphDataHelper.getNodeType(node);
            String id = GraphDataHelper.getNodeId(node);
            require(type != null && TYPES.contains(type) && node.get("id") instanceof String
                    && id != null && ID.matcher(id).matches() && ids.add(id)
                    && idByType.putIfAbsent(type, id) == null);
            dataByType.put(type, mapper.valueToTree(GraphDataHelper.getNodeData(node)));
        }
        String start = idByType.get("start");
        String retrieval = idByType.get("knowledge-retrieval");
        String llm = idByType.get("llm");
        String end = idByType.get("end");
        Set<List<String>> expectedEdges = Set.of(List.of(start, retrieval), List.of(retrieval, llm), List.of(llm, end));
        Set<List<String>> actualEdges = new HashSet<>();
        for (var edge : edges) {
            require(edge.get("source") instanceof String && edge.get("target") instanceof String
                    && actualEdges.add(List.of((String) edge.get("source"), (String) edge.get("target"))));
        }
        require(actualEdges.equals(expectedEdges));

        JsonNode startVariables = dataByType.get("start").path("variables");
        require(startVariables.isArray() && startVariables.size() == 1
                && "question".equals(startVariables.get(0).path("variable").asText())
                && Set.of("text-input", "paragraph").contains(startVariables.get(0).path("type").asText()));
        ObjectNode startData = mapper.createObjectNode();
        startData.putArray("variables").addObject().put("variable", "question").put("label", "问题")
                .put("type", "paragraph").put("required", true).put("max_length", 2000).putArray("options");

        ObjectNode retrievalData = retrievalData(mapper, dataByType.get("knowledge-retrieval"), corpus, start);
        ObjectNode llmData = llmData(mapper, dataByType.get("llm"), start, retrieval);
        JsonNode outputs = dataByType.get("end").path("outputs");
        require(outputs.isArray() && outputs.size() == 1
                && "answer".equals(outputs.get(0).path("variable").asText())
                && outputs.get(0).path("value_selector").equals(selector(mapper, llm, "text")));
        ObjectNode endData = mapper.createObjectNode();
        endData.putArray("outputs").addObject().put("variable", "answer").put("value_type", "string")
                .set("value_selector", selector(mapper, llm, "text"));

        // 只投影运行所需字段，避免把未校验的其他图配置一起送给正式用例。
        return new Prepared(Map.of("nodes", List.of(node(mapper, start, "start", "问题", startData),
                node(mapper, retrieval, "knowledge-retrieval", "判题资料检索", retrievalData),
                node(mapper, llm, "llm", "依据资料回答", llmData), node(mapper, end, "end", "回答", endData)),
                "edges", List.of(edge(start, retrieval, "start", "knowledge-retrieval"),
                        edge(retrieval, llm, "knowledge-retrieval", "llm"), edge(llm, end, "llm", "end"))), retrieval);
    }

    private static ObjectNode retrievalData(ObjectMapper mapper, JsonNode raw, UUID corpus, String start) {
        return retrievalData(mapper, raw, corpus, selector(mapper, start, "question"));
    }

    static ObjectNode retrievalData(ObjectMapper mapper, JsonNode raw, UUID corpus, JsonNode query) {
        ArrayNode allowedDataset = mapper.createArrayNode().add(corpus.toString());
        require(raw.path("dataset_ids").equals(allowedDataset)
                && raw.path("query_variable_selector").equals(query)
                && "multiple".equals(raw.path("retrieval_mode").asText())
                && "disabled".equals(raw.path("metadata_filtering_mode").asText("disabled")));
        JsonNode options = raw.path("multiple_retrieval_config");
        int top = options.path("top_k").asInt(-1);
        require(options.path("top_k").isIntegralNumber() && top >= 1 && top <= 10);
        ObjectNode result = mapper.createObjectNode().put("retrieval_mode", "multiple").put("metadata_filtering_mode", "disabled");
        result.set("dataset_ids", allowedDataset);
        result.set("query_variable_selector", query);
        ObjectNode retrievalConfig = result.putObject("multiple_retrieval_config").put("top_k", top);
        if (options.path("score_threshold").isNumber()) {
            double threshold = options.path("score_threshold").asDouble();
            require(threshold >= 0 && threshold <= 1);
            retrievalConfig.put("score_threshold", threshold);
        }
        boolean rerank = options.path("reranking_enable").asBoolean(false);
        retrievalConfig.put("reranking_enable", rerank);
        if (rerank) {
            JsonNode configuredModel = options.path("reranking_model");
            require("reranking_model".equals(options.path("reranking_mode").asText("reranking_model"))
                    && bounded(configuredModel.path("provider"), 255) && bounded(configuredModel.path("model"), 255));
            retrievalConfig.putObject("reranking_model").put("provider", configuredModel.path("provider").asText())
                    .put("model", configuredModel.path("model").asText());
        }
        return result;
    }

    private static ObjectNode llmData(ObjectMapper mapper, JsonNode raw, String start, String retrieval) {
        JsonNode context = raw.path("context");
        require(context.path("enabled").asBoolean(false)
                && context.path("variable_selector").equals(selector(mapper, retrieval, "result")));
        JsonNode model = raw.path("model");
        require(bounded(model.path("provider"), 255) && bounded(model.path("name"), 255)
                && "chat".equals(model.path("mode").asText()));
        ObjectNode result = mapper.createObjectNode();
        result.putObject("context").put("enabled", true).set("variable_selector", selector(mapper, retrieval, "result"));
        result.putObject("vision").put("enabled", false);
        result.put("reasoning_format", "separated");
        ObjectNode parameters = result.putObject("model").put("provider", model.path("provider").asText())
                .put("name", model.path("name").asText()).put("mode", "chat").putObject("completion_params");
        model.path("completion_params").fields().forEachRemaining(entry -> {
            if (MODEL_PARAMS.contains(entry.getKey()) && entry.getValue().isNumber()) {
                parameters.set(entry.getKey(), entry.getValue());
            }
        });
        require(!parameters.has("max_tokens") || parameters.path("max_tokens").asInt() >= 1
                && parameters.path("max_tokens").asInt() <= 4096);
        parameters.putIfAbsent("max_tokens", mapper.getNodeFactory().numberNode(2048));

        JsonNode prompts = raw.path("prompt_template");
        require(prompts.isArray() && !prompts.isEmpty() && prompts.size() <= 8);
        String question = "{{#" + start + ".question#}}";
        String source = "{{#context#}}";
        ArrayNode projected = result.putArray("prompt_template");
        StringBuilder allText = new StringBuilder();
        for (JsonNode prompt : prompts) {
            String role = prompt.path("role").asText();
            require(Set.of("system", "user", "assistant").contains(role) && bounded(prompt.path("text"), 8000));
            String text = prompt.path("text").asText();
            // 真实检索材料必须参与回答，且隐藏输入不得解析为环境变量或其他数据源。
            require(!text.replace(question, "").replace(source, "").contains("{{#"));
            allText.append(text);
            projected.addObject().put("role", role).put("text", text);
        }
        require(allText.length() <= 16000 && allText.indexOf(question) >= 0 && allText.indexOf(source) >= 0);
        return result;
    }

    private static boolean bounded(JsonNode field, int limit) {
        return field.isTextual() && !field.asText().isBlank() && field.asText().length() <= limit;
    }

    private static ArrayNode selector(ObjectMapper mapper, String node, String variable) {
        return mapper.createArrayNode().add(node).add(variable);
    }

    static Map<String, Object> node(ObjectMapper mapper, String id, String type, String title, ObjectNode data) {
        // 普通运行的鉴权递归访问 Map/List，正式判题投影也必须保留同样的数据结构。
        Map<String, Object> fields = mapper.convertValue(data.put("type", type).put("title", title), new TypeReference<>() {});
        return Map.of("id", id, "type", "custom", "data", fields);
    }

    static Map<String, Object> edge(String source, String target, String sourceType, String targetType) {
        return Map.of("id", source + "-" + target, "type", "custom", "source", source, "target", target,
                "sourceHandle", "source", "targetHandle", "target", "data",
                Map.of("sourceType", sourceType, "targetType", targetType, "isInLoop", false, "isInIteration", false));
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("请连接本题资料的检索结果与大模型上下文，并配置 answer 输出");
    }
}
