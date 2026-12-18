package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** 参考图发布和学生隐藏用例使用同一套编译约束。只执行通过检查的图，不重写学生的节点参数。 */
public record GradingPlan(WorkflowPlan plan, Set<String> retrievalIds) {
    public static GradingPlan compile(JsonNode graph, UUID dataset) {
        return compile(graph, dataset, Map.of(), false);
    }

    public static GradingPlan compile(JsonNode graph, UUID dataset, Map<String, TrajectorySpec> rules, boolean reference) {
        var plan = WorkflowCompiler.compile(graph);
        rules.values().forEach(rule -> rule.validate(plan, reference));
        var steps = plan.allSteps();
        require(steps.size() <= 10, "自动判题最多支持 10 个节点");
        var retrievals = new HashSet<String>();
        for (var step : steps) {
            // 隐藏题目不能通过第三方工具、网络或脚本离开评测范围，容器子图也必须逐一检查。
            var operation = step.operation();
            require(!(operation instanceof Http || operation instanceof Document || operation instanceof SandboxCode)
                            && (!ToolCatalog.usesExternalTool(operation)
                            || operation instanceof Agent && rules.containsKey(step.id())),
                    "自动判题不能使用外部工具、HTTP、脚本或文档全文读取节点");
            if (operation instanceof Start start) {
                require(start.variables().stream().allMatch(input -> input.kind() == Kind.TEXT
                                && !input.attachment() && input.choices().isEmpty()),
                        "自动判题只支持文本和段落输入");
            } else if (operation instanceof Retrieval retrieval) {
                require(plan.steps().contains(step) && retrieval.dataset().equals(dataset),
                        "判题检索只能在容器外使用指定的共享知识库");
                retrievals.add(step.id());
            }
        }
        return new GradingPlan(plan, Set.copyOf(retrievals));
    }

    /** 知识问答只认实际参与模型提示词的检索证据。 */
    public String knowledgeQuestion() {
        var steps = plan.steps();
        require(steps.stream().map(Step::type).toList().equals(List.of("start", "knowledge-retrieval", "llm", "end"))
                        && steps.stream().skip(1).allMatch(step -> step.control().size() == 1),
                "知识问答须按开始、知识检索、大模型和结束的顺序连接");
        var input = ((Start) steps.get(0).operation()).variables();
        var question = new Reference(steps.get(0).id(), "question", Kind.TEXT);
        var retrieval = (Retrieval) steps.get(1).operation();
        require(input.size() == 1 && "question".equals(input.get(0).name()) && input.get(0).required()
                        && retrieval.query().equals(question), "知识检索须使用唯一的必填文本输入 question");
        var chat = (Chat) steps.get(2).operation();
        var references = chat.prompts().stream().flatMap(prompt -> prompt.body().parts().stream())
                .map(Part::reference).filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        require(references.equals(Set.of(question, new Reference(steps.get(1).id(), "result", Kind.PASSAGES))),
                "大模型提示词必须引用问题与检索结果");
        var end = (End) steps.get(3).operation();
        require(end.outputs().equals(Map.of("answer", new Reference(steps.get(2).id(), "text", Kind.TEXT))),
                "结束节点须将大模型文本输出为 answer");
        return steps.get(1).id();
    }
}
