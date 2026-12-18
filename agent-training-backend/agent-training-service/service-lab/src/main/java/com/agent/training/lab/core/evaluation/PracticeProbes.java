package com.agent.training.lab.core.evaluation;

import com.agent.training.common.workflow.plan.PracticeScenario;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.GenericGradingConfig.Case;
import com.agent.training.task.dto.GenericGradingConfig.CheckType;
import com.agent.training.task.dto.PracticeTrial.Probe;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Status;

/** 用小型错误工作流挑战用例。只执行本地模板和内置工具，走与正式交卷相同的图校验、取证和确定性评分。 */
@Component
@RequiredArgsConstructor
public class PracticeProbes {
    // 没有冻结环境时部分查询会转发到资源服务。探测绝不代替教师发出这些请求。
    private static final Set<String> LOCAL = Set.of("writing.proofread", "text.trim");
    private final GenericEvaluationRunner runner;
    private final ObjectMapper json;

    private record Program(String code, String name, String tool, String argument, String literal) {}

    List<Probe> test(GenericGradingConfig config, int index, UUID teacher, JsonNode reference) {
        var item = config.cases().get(index);
        var samples = config.cases().stream().filter(c -> c.sample() != null).toList();
        if (samples.isEmpty()) return List.of();
        var first = samples.get(0);
        var outputs = config.cases().stream().flatMap(c -> c.checks().stream()).map(GenericGradingConfig.Check::output)
                .filter(Objects::nonNull).distinct().sorted().toList();
        if (outputs.isEmpty() || outputs.size() > 8 || item.inputs().isEmpty()) {
            return List.of(new Probe("constant", "写死公开答案", "UNKNOWN", "当前输入或输出数量不适用此探测"));
        }
        String input = item.inputs().containsKey("question") ? "question" : item.inputs().keySet().stream().sorted().findFirst().orElseThrow();
        String tool = tool(first.scenario(), reference);
        var programs = new ArrayList<Program>();
        programs.add(new Program("constant", "写死公开答案", null, null, first.sample()));
        programs.add(new Program("echo", "直接复述输入", null, null, null));
        String memorized = samples.stream().filter(sample -> sample.inputs().equals(item.inputs()))
                .map(Case::sample).findFirst().orElse("不知道");
        programs.add(new Program("memorize", "仅记住公开样例", null, null, memorized));
        // 只用词表也能通过的情况值得单独提示，不能由参考图通过推断用例充分。
        String words = config.cases().stream().flatMap(c -> c.checks().stream())
                .filter(c -> c.type() == CheckType.CONTAINS && c.expected().isTextual())
                .map(c -> c.expected().textValue()).distinct().collect(Collectors.joining(" "));
        if (!words.isBlank()) programs.add(new Program("keywords", "堆叠全部关键词", null, null, words));
        if (tool != null) {
            programs.add(new Program("ignore-result", "调用工具后忽略结果", tool, null, first.sample()));
            programs.add(new Program("fixed-argument", "始终用首例参数查询", tool, first.inputs().get(input), null));
            if ("travel.weather".equals(tool)) {
                programs.add(new Program("skip-next", "只查天气，遗漏开放时间", tool, null, null));
            }
        }
        return programs.stream().map(program -> run(program, input, outputs, item, config, teacher)).toList();
    }

    private Probe run(Program program, String input, List<String> outputs, Case item, GenericGradingConfig config, UUID teacher) {
        if (program.tool() != null && !LOCAL.contains(program.tool()) && item.scenario() == null) {
            return new Probe(program.code(), program.name(), "UNKNOWN", "未冻结工具环境，跳过外部查询");
        }
        try {
            var graph = graph(program, input, outputs, item);
            var work = runner.prepare(graph, config, item, teacher, UUID.randomUUID(), KnowledgeQaEngine.CaseAttempt.preview());
            var result = work.answer();
            if (result.status() == Status.FAILED && result.checks().stream().noneMatch(c -> "GRAPH".equals(c.code()))) {
                var detail = result.checks().stream().filter(c -> c.status() == Status.FAILED)
                        .map(MeetingNotesEvaluation.Check::message).findFirst().orElse("未达到题目要求");
                return new Probe(program.code(), program.name(), "FAILED", detail);
            }
            if (result.status() == Status.PASSED) return new Probe(program.code(), program.name(), "PASSED", "该解法也满足当前用例");
            // 语义评审可能收费。不给未调用的模型伪造结论，也不把无效图或资源异常算成拦截成功。
            return new Probe(program.code(), program.name(), "UNKNOWN",
                    work.needsJudge() ? "未追加语义评审调用" : "运行或证据不足，无法判断");
        } catch (RuntimeException unavailable) {
            return new Probe(program.code(), program.name(), "UNKNOWN", "此解法不适用或暂时无法运行");
        }
    }

    private Map<String, Object> graph(Program program, String input, List<String> outputs, Case test) {
        var graph = json.createObjectNode();
        var nodes = graph.putArray("nodes");
        var edges = graph.putArray("edges");
        var variables = nodes.addObject().put("id", "start").putObject("data").put("type", "start").putArray("variables");
        test.inputs().keySet().forEach(key -> variables.addObject().put("variable", key).put("type", "paragraph")
                .put("required", false).put("max_length", 12000));
        String source = "start";
        String field = input;
        if (program.tool() != null) {
            var args = nodes.addObject().put("id", "lookup").putObject("data")
                    .put("type", "tool").put("tool", program.tool()).putObject("arguments");
            if (program.argument() == null) args.putObject("text").putArray("ref").add("start").add(input);
            else args.put("text", program.argument());
            edges.addObject().put("source", source).put("target", "lookup");
            source = "lookup";
            field = "text";
            if ("travel.weather".equals(program.tool()) && "ignore-result".equals(program.code())) {
                // 故意走完两次查询但丢弃结果，与只做第一步的反例分开观察。
                nodes.addObject().put("id", "hours").putObject("data").put("type", "tool")
                        .put("tool", "travel.hours").putObject("arguments")
                        .putObject("text").putArray("ref").add(source).add(field);
                edges.addObject().put("source", source).put("target", "hours");
                source = "hours";
            }
        }
        var selectors = json.createArrayNode();
        var answers = answers(program, outputs);
        for (String output : outputs) {
            if (program.literal() != null) {
                String literal = answers == null ? program.literal() : answers.path(output).textValue();
                if (literal == null || literal.contains("{{") || literal.contains("{%") || literal.contains("{#")
                        || literal.length() > 4000) throw new IllegalArgumentException("样例不适用于静态文本模板");
                String reply = "reply" + selectors.size();
                nodes.addObject().put("id", reply).putObject("data").put("type", "template-transform")
                        .put("template", literal).putArray("variables");
                edges.addObject().put("source", source).put("target", reply);
                source = reply;
                field = "output";
            }
            selectors.addObject().put("variable", output).putArray("value_selector").add(source).add(field);
        }
        nodes.addObject().put("id", "end").putObject("data").put("type", "end").set("outputs", selectors);
        edges.addObject().put("source", source).put("target", "end");
        return json.convertValue(graph, new TypeReference<>() {});
    }

    private JsonNode answers(Program program, List<String> outputs) {
        if (program.literal() == null || outputs.size() == 1 || "keywords".equals(program.code())
                || "memorize".equals(program.code()) && "不知道".equals(program.literal())) return null;
        try {
            return json.readTree(program.literal());
        } catch (com.fasterxml.jackson.core.JsonProcessingException malformed) {
            throw new IllegalArgumentException("多输出公开答案须为按字段组织的 JSON 对象", malformed);
        }
    }

    private static String tool(PracticeScenario scene, JsonNode graph) {
        if (scene != null) return switch (scene.kind()) {
            case "stock" -> "library.stock";
            case "room" -> "room.book";
            case "order" -> "order.cancel";
            case "lookup" -> "data.lookup";
            case "travel" -> "travel.weather";
            default -> null;
        };
        if (graph != null) {
            for (var node : graph.path("graph").path("nodes")) {
                var data = node.path("data");
                if (LOCAL.contains(data.path("tool").asText())) return data.path("tool").asText();
                for (var tool : data.path("tools")) if (LOCAL.contains(tool.asText())) return tool.asText();
            }
        }
        return null;
    }
}
