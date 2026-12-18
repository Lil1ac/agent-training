package com.agent.training.common.workflow.plan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;
import static com.agent.training.common.workflow.plan.WorkflowPlan.*;

/** 在首次调用前检查所有控制路径。保守地认为每个出口都可能命中，不推断两组比较的逻辑蕴含。 */
final class RouteCoverage {
    private RouteCoverage() {}

    static void validate(List<Step> steps, String required) {
        var ports = new HashMap<String, Set<String>>();
        var inScope = new HashSet<String>();
        for (var step : steps) {
            inScope.add(step.id());
            for (var inlet : step.control()) ports.computeIfAbsent(inlet.source(), k -> new HashSet<>()).add(inlet.port());
        }
        // 一个场景只记录真正执行过的节点及其选中端口。未运行的嵌套分支不会增加场景数。
        List<Map<String, String>> paths = new ArrayList<>();
        paths.add(new HashMap<>());
        for (var step : steps) {
            var options = new LinkedHashSet<String>();
            if (step.operation() instanceof Conditions.Choice choice) {
                for (var branch : choice.branches()) options.add(branch.port());
                options.add("false");
                require(options.equals(ports.get(step.id())), "请连接所有条件出口并移除无效的分支连线");
            } else if (step.operation() instanceof StructuredModel classifier && !classifier.classes().isEmpty()) {
                options.addAll(classifier.classes().keySet());
                require(options.equals(ports.get(step.id())), "请连接所有分类出口并移除无效的分类连线");
            } else options.add("source");
            var next = new ArrayList<Map<String, String>>();
            for (var path : paths) {
                boolean active = step.control().isEmpty()
                        || step.control().stream().anyMatch(edge -> edge.port().equals(path.get(edge.source())));
                if (!active) {
                    require(!(step.operation() instanceof End || step.operation() instanceof Answer)
                            && !step.id().equals(required), "部分分支没有可用的输出");
                    require(next.size() < 1024, "条件路径过多，请拆分工作流");
                    next.add(path);
                    continue;
                }
                if (step.operation() instanceof Merge merge) {
                    require(merge.alternatives().stream().anyMatch(ref -> !inScope.contains(ref.node()) || path.containsKey(ref.node())),
                            "存在没有聚合结果的分支");
                } else {
                    for (var id : step.reads()) require(!inScope.contains(id) || path.containsKey(id),
                            "存在未执行的上游引用，请先用变量聚合器合并分支");
                }
                for (String option : options) {
                    if (step.operation() instanceof ContainerPlan.Assign assign) {
                        // 同一轮的多个赋值可并行，但不能写同一字段。互斥分支允许给同一变量赋值。
                        for (var update : assign.changes()) {
                            require(path.putIfAbsent("@" + update.target().field(), "write") == null,
                                    "同一条执行路径中不能重复写入循环变量");
                        }
                    }
                    var selected = options.size() == 1 ? path : new HashMap<>(path);
                    selected.put(step.id(), option);
                    next.add(selected);
                }
                require(next.size() <= 1024, "条件路径过多，请拆分工作流");
            }
            paths = next;
        }
    }
}
