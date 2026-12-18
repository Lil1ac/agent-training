package com.agent.training.lab.core.evaluation;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 评分请求内的只读引文表。编号不会跨项复用，模型看不到其他作答或原始检索服务。 */
final class JudgeSources {
    record Passage(String citation, Map<String, String> excerpts) {}
    record Item(String code, String criterion, String referenceText, Map<String, String> output, List<Passage> retrieved) {}
    private record Entry(String code, String text) {}

    private final Map<String, Entry> index = new LinkedHashMap<>();
    private final List<Item> items;

    JudgeSources(List<GenericEvaluationJudge.Item> input) {
        items = input.stream().map(item -> new Item(item.code(), item.criterion(), item.referenceText(),
                excerpts(item.code(), item.output()), item.retrieved().stream()
                .map(hit -> new Passage(hit.citation(), excerpts(item.code(), hit.text()))).toList())).toList();
    }

    List<Item> items() { return items; }

    OutputContract contract() {
        return new OutputContract(OutputContract.Kind.JUDGMENTS, items.stream().map(Item::code).toList(),
                List.copyOf(index.keySet()));
    }

    String resolve(String code, String id) {
        var entry = index.get(id);
        return entry != null && entry.code().equals(code) ? entry.text() : null;
    }

    private Map<String, String> excerpts(String code, String text) {
        var parts = new LinkedHashMap<String, String>();
        // 短材料按行定位。密集多行材料按连续原文切分，防止大量换行膨胀为几千个编号。
        if (text.lines().limit(17).count() > 16) split(code, parts, text);
        else text.lines().forEach(line -> split(code, parts, line));
        return parts;
    }

    private void split(String code, Map<String, String> parts, String line) {
        for (int start = 0; start < line.length();) {
            int end = Math.min(start + 240, line.length());
            if (end < line.length() && Character.isHighSurrogate(line.charAt(end - 1))) end--;
            var text = line.substring(start, end);
            start = end;
            if (text.isBlank()) continue;
            if (index.size() >= 512) throw new IllegalArgumentException("评分证据片段过多");
            String id = String.format(java.util.Locale.ROOT, "E%03d", index.size() + 1);
            index.put(id, new Entry(code, text));
            parts.put(id, text);
        }
    }
}
