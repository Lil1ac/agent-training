package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** 发布端和执行端共用的封闭协议。只允许确定的参数与文本结果，规则不能携带可执行表达式或工具地址。 */
public record TrajectorySpec(String agentId, String output, List<List<Action>> paths, Integer maxCalls, Integer maxTokens) {
    public record Action(String tool, JsonNode arguments, String response, String cite) {
        public boolean accepts(String actualTool, JsonNode actualArgs) {
            // JSON 对象无顺序，数字按值比较，字符串 "1" 与数字 1 仍然不同。
            return tool.equals(actualTool) && arguments.equals((a, b) ->
                    a.isNumber() && b.isNumber() ? a.decimalValue().compareTo(b.decimalValue())
                            : a.equals(b) ? 0 : 1, actualArgs);
        }
    }

    public static TrajectorySpec parse(String output, JsonNode raw) {
        fields(raw, Set.of("agentId", "paths", "maxCalls", "maxTokens"));
        require(raw.toString().length() <= 16000, "单条过程规则不能超过 16000 个字符");
        String id = raw.path("agentId").textValue();
        require(id != null && id.matches("[A-Za-z0-9_-]{1,128}"), "请选择过程规则对应的 Agent 节点");
        Integer calls = limit(raw, "maxCalls", 5);
        Integer tokens = limit(raw, "maxTokens", 1000000);
        var alternatives = raw.path("paths");
        require(alternatives.isArray() && !alternatives.isEmpty() && alternatives.size() <= 6,
                "过程规则需指定 1 至 6 条可替代的工具路径");
        var paths = new ArrayList<List<Action>>();
        var mocks = new ArrayList<Action>();
        for (var path : alternatives) {
            require(path.isArray() && !path.isEmpty() && path.size() <= (calls == null ? 5 : calls),
                    "每条路径至少有一步，不能超过工具调用上限");
            var actions = new ArrayList<Action>();
            for (var item : path) {
                var action = action(item);
                require(actions.stream().noneMatch(a -> a.accepts(action.tool(), action.arguments())),
                        "同一路径不能重复完全相同的工具调用");
                if (action.response() != null) {
                    require(mocks.stream().noneMatch(a -> a.accepts(action.tool(), action.arguments())
                            && !a.response().equals(action.response())), "同一组工具参数的模拟结果必须一致");
                    mocks.add(action);
                }
                actions.add(action);
            }
            paths.add(List.copyOf(actions));
        }
        return new TrajectorySpec(id, output, List.copyOf(paths), calls, tokens);
    }

    private static Action action(JsonNode step) {
        fields(step, Set.of("tool", "arguments", "response", "cite"));
        String tool = step.path("tool").textValue();
        var arguments = step.path("arguments");
        require(tool != null && arguments.isObject(), "工具步骤须指定 tool 和 arguments 对象");
        String response = step.path("response").textValue();
        String cite = step.path("cite").textValue();
        require(!step.has("cite") || cite != null, "cite 须指定工具输出字段");
        if (ToolCatalog.external(tool)) {
            require(response != null && !response.isBlank() && response.length() <= 4000
                            && arguments.size() <= 8 && (cite == null || "text".equals(cite)),
                    "第三方工具必须指定模拟文本 response，引用字段为 text");
            arguments.fields().forEachRemaining(field -> {
                var value = field.getValue();
                require(field.getKey().matches("[A-Za-z_][A-Za-z0-9_]{0,63}") &&
                        (value.isTextual() || value.isNumber() && Double.isFinite(value.doubleValue())
                        || value.isBoolean()), "第三方工具模拟参数须为有名称的标量");
            });
        } else {
            require(!step.has("response"), "内置工具按实际参数运行，不接受模拟结果");
            var result = ToolCatalog.invoke(tool, arguments);
            require(cite == null || result.path(cite).isValueNode() && !result.path(cite).asText().isBlank(),
                    "cite 须指向非空的工具标量结果");
        }
        return new Action(tool, arguments.deepCopy(), response, cite);
    }

    private static Integer limit(JsonNode raw, String name, int max) {
        if (!raw.has(name)) return null;
        var value = raw.get(name);
        require(value.isIntegralNumber() && value.canConvertToInt() && value.intValue() >= 1 && value.intValue() <= max,
                name + " 须为 1 至 " + max + " 的整数");
        return value.intValue();
    }

    private static void fields(JsonNode raw, Set<String> allowed) {
        require(raw != null && raw.isObject(), "过程规则及每步动作须为对象");
        raw.fieldNames().forEachRemaining(name -> require(allowed.contains(name), "过程规则包含未知字段"));
    }

    public String response(String tool, JsonNode args) {
        return paths.stream().flatMap(List::stream).filter(a -> a.accepts(tool, args))
                .map(Action::response).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /** 约束检查与实际交卷同源。允许学生只选等价路径之一，不能把闲置 Agent 接在无关答案旁边骗分。 */
    void validate(WorkflowPlan plan, boolean reference) {
        var op = plan.steps().stream().filter(s -> s.id().equals(agentId)).map(Step::operation).findFirst().orElse(null);
        require(op instanceof Agent, "过程规则必须绑定顶层 Agent");
        var agent = (Agent) op;
        var end = plan.steps().get(plan.steps().size() - 1).operation();
        var target = new Reference(agentId, "text", Kind.TEXT);
        require(end instanceof End e && target.equals(e.outputs().get(output))
                        || end instanceof Answer a && "answer".equals(output)
                        && a.body().parts().size() == 1 && target.equals(a.body().parts().get(0).reference()),
                "过程规则的输出须直接引用指定 Agent 的 text");
        long feasible = paths.stream().filter(path -> path.size() < agent.maxSteps()
                && path.stream().allMatch(action -> agent.tools().contains(action.tool()))).count();
        require(reference ? feasible == paths.size() : feasible > 0, "Agent 允许的工具或最大轮次与过程规则不匹配");
        for (String name : agent.tools()) {
            require(!ToolCatalog.external(name) || paths.stream().flatMap(List::stream)
                    .anyMatch(a -> name.equals(a.tool()) && a.response() != null), "缺少第三方工具的模拟响应");
        }
    }
}
