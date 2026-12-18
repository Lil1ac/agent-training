package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.workflow.plan.StructuredModel;
import com.agent.training.resource.client.PracticeDataClient.Receipt;
import com.agent.training.common.workflow.plan.ToolCatalog;
import com.agent.training.common.workflow.plan.WorkflowPlan;
import com.agent.training.lab.common.runtime.dag.NodeJournal;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** 只在评测协调线程写入。隐藏用例与普通评测不收集节点输入输出。 */
public final class GradingUsage implements NodeJournal {
    public record Frame(String nodeId, String type, String owner, Integer index, String phase, Integer turn,
                        String status, long millis, String inputs, String output, String hint,
                        Long inputTokens, Long outputTokens, Integer exchange) {}

    public record Snapshot(int steps, int models, int tools, long millis, Set<String> actions, List<String> path,
                           long inputTokens, long outputTokens, int measuredModels, List<Frame> replay,
                           boolean truncated, String stopped) {
        public Snapshot(int steps, int models, int tools, long millis, Set<String> actions, List<String> path) {
            this(steps, models, tools, millis, actions, path, 0, 0, 0, List.of(), false, null);
        }
    }

    public record Observed(String query, Receipt receipt) {}
    // 工具在并行节点线程内完成，协调线程只在本轮结束后读取证据。
    private final java.util.Queue<Observed> receipts = new java.util.concurrent.ConcurrentLinkedQueue<>();
    void observe(String query, Receipt receipt) { receipts.add(new Observed(query,receipt)); }
    public List<Observed> receipts() { return List.copyOf(receipts); }

    private final Map<String, WorkflowPlan.Step> stepsById = new HashMap<>();
    private final List<String> path = new ArrayList<>();
    private final Set<String> actions = new HashSet<>();
    private final List<Frame> frames = new ArrayList<>();
    private final Map<String, String> captured = new HashMap<>();
    private final com.agent.training.task.dto.PracticeProblem.Settings limits;
    private final boolean replay;
    private int steps, tools, models, measuredModels;
    private Integer exchange;
    private final Set<String> completedAgents=new HashSet<>();

    public void exchange(int number) {
        exchange = number;
        completedAgents.clear();
        actions.remove("memory");
    }

    public void mismatch(int number) { actions.add("dialogue-failed:"+number); }

    private void observeCommunication(WorkflowPlan.Step step, String phase) {
        var op=step.operation();
        var chat=op instanceof WorkflowPlan.Agent agent ? agent.chat() : op instanceof WorkflowPlan.Chat c ? c : null;
        if(chat==null)return;
        if(exchange!=null && exchange>1 && chat.historyTurns()>0) actions.add("memory");
        // 智能体协作须有本轮实际已完成的上游 Agent，且其文本被下游 Agent 的提示词引用。
        if(op instanceof WorkflowPlan.Agent && phase==null) {
            boolean shared=chat.prompts().stream().flatMap(p->p.body().parts().stream())
                    .map(WorkflowPlan.Part::reference).filter(java.util.Objects::nonNull)
                    .anyMatch(ref -> "text".equals(ref.field()) && completedAgents.contains(ref.node()));
            if(shared) actions.add("teamwork");
            completedAgents.add(step.id());
        }
    }
    private long inputTokens, outputTokens;
    private int remaining = 32_768;
    private String stopped;
    private boolean truncated;
    private final long start = System.nanoTime();

    public GradingUsage(WorkflowPlan plan) {
        this(plan, null, false);
    }

    public GradingUsage(WorkflowPlan plan, com.agent.training.task.dto.PracticeProblem.Settings limits, boolean replay) {
        this.limits = limits;
        this.replay = replay && limits != null;
        for (var step : plan.allSteps()) stepsById.put(step.id(), step);
    }

    @Override
    public WorkflowDag.Entry begin(WorkflowDag.Node node, String key, Map<String, JsonNode> inputs) {
        var location = node.location();
        var step = stepsById.get(location.source());
        if (step == null) return null;
        boolean normal = location.phase() == null;
        boolean model = model(step, location.phase());
        boolean tool = step.operation() instanceof ToolCatalog.Call;
        if ("tool".equals(location.phase())) {
            // Agent 读取已有观察不发出外部调用，最后一个依赖是本轮决策。
            var deps = node.dependencies();
            var decision = inputs.get(deps.get(deps.size() - 1));
            tool = decision != null && "tool".equals(decision.at("/action/type").asText());
        }
        // 并行分支在提交线程池前逐个占位，不能等所有分支返回后才判断超额。
        if (limits != null) {
            if (normal && full(steps, limits.maxSteps())) stop("执行步数已达上限", node, step);
            if (model && full(models, limits.maxModels())) stop("模型调用次数已达上限", node, step);
            // 只对已经收到的模型用量作判断，在途请求由用例结束时的证据检查统一核算。
            if (model && limits.maxTokens() != null && inputTokens >= (long) limits.maxTokens() - outputTokens) {
                stop("已消耗全部 Token 预算", node, step);
            }
            if (tool && full(tools, limits.maxTools())) stop("工具调用次数已达上限", node, step);
            if (full(elapsed(), limits.maxMillis())) stop("执行时间已达上限", node, step);
        }
        if (normal) steps++;
        if (model) models++;
        if (tool) tools++;
        if (replay && frames.size() < 64) {
            // 只记录受控的数据流产物，不记录模型的系统上下文、服务绑定或上游认证信息。
            var view = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
            int bytes = 0;
            for (var entry : inputs.entrySet()) {
                if (bytes >= 3072) { truncated = true; break; }
                view.set(entry.getKey(), entry.getValue());
                bytes += entry.getValue().toString().length();
            }
            captured.put(node.id(), clip(view));
        }
        return null;
    }

    private boolean full(long value, Integer max) { return max != null && value >= max; }
    private long elapsed() { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start); }

    private void stop(String reason, WorkflowDag.Node node, WorkflowPlan.Step step) {
        stopped = reason;
        record(node, step, "LIMIT", 0, null, reason, null, null);
        throw new StopRequested();
    }

    private static boolean model(WorkflowPlan.Step step, String phase) {
        return "model".equals(phase) || phase == null && (step.operation() instanceof WorkflowPlan.Chat
                || step.operation() instanceof StructuredModel);
    }

    @Override
    public void commit(WorkflowDag.Node node, String key, WorkflowDag.Trace trace, JsonNode output) {
        var location = node.location();
        var step = stepsById.get(location.source());
        if (step == null) return;
        Long input = null, generated = null;
        if (output != null && model(step, location.phase())) {
            var in = output.at("/usage/prompt_tokens");
            var out = output.at("/usage/completion_tokens");
            if (in.isIntegralNumber() && out.isIntegralNumber() && in.asLong() >= 0 && out.asLong() >= 0) {
                input = in.asLong();
                generated = out.asLong();
                inputTokens += input;
                outputTokens += generated;
                measuredModels++;
            }
        }
        record(node, step, trace.status().name(), trace.elapsedMillis(), output, trace.hint(), input, generated);
        if (!trace.status().succeeded() || output == null) return;
        observeCommunication(step,location.phase());
        if ("model".equals(location.phase())) return;
        if ("tool".equals(location.phase())) {
            if (output.has("result") && output.hasNonNull("name")) tool(output.get("name").asText());
        } else if (step.operation() instanceof ToolCatalog.Call call) {
            tool(call.tool().name());
        } else if ("loop".equals(step.type())) {
            String exit = output.path("exit").asText();
            if ("condition".equals(exit) || "break".equals(exit)) actions.add("loop");
            path.add("loop:" + exit);
        } else {
            actions.add(step.type());
            path.add(step.type());
        }
    }

    private void record(WorkflowDag.Node node, WorkflowPlan.Step step, String status, long millis, JsonNode output,
                        String hint, Long input, Long generated) {
        if (!replay) return;
        var upstream = captured.remove(node.id());
        if (frames.size() >= 64) { truncated = true; return; }
        var loc = node.location();
        frames.add(new Frame(loc.source(), step.type(), loc.owner(), loc.index(), loc.phase(), loc.turn(),
                status, millis, upstream, clip(output), hint, input, generated, exchange));
    }

    private String clip(JsonNode data) {
        if (data == null) return null;
        if (remaining == 0) { truncated = true; return "…"; }
        var text = data.toString();
        int count = Math.min(remaining, Math.min(text.length(), 3072));
        if (count < text.length() && Character.isHighSurrogate(text.charAt(count - 1))) count--;
        remaining -= count;
        if (text.length() == count) return text;
        truncated = true;
        return text.substring(0, count) + "…";
    }

    private void tool(String name) {
        actions.add("tool:" + name);
        path.add(name);
    }

    public Snapshot snapshot() {
        return new Snapshot(steps, models, tools, elapsed(), Set.copyOf(actions), List.copyOf(path), inputTokens,
                outputTokens, measuredModels, List.copyOf(frames), truncated, stopped);
    }
}
