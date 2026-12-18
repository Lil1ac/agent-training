package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.workflow.plan.WorkflowPlan;
import com.agent.training.common.workflow.plan.ToolCatalog;
import com.agent.training.common.workflow.plan.SandboxCode;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.lab.common.runtime.WorkflowRun;
import com.agent.training.lab.common.runtime.dag.NodeJournal;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static com.agent.training.lab.common.runtime.student.StudentRunStore.*;

/** 事件即检查点。恢复时只重建内存索引和审计上下文，不向浏览器重复发布已提交事件。 */
final class StudentNodeJournal implements NodeJournal {
    private final StudentRunStore store;
    private final Claim claim;
    private final ObjectMapper json;
    private final String engineId;
    private final com.fasterxml.jackson.databind.node.ArrayNode auditSteps;
    private final Map<String, WorkflowPlan.Step> steps = new LinkedHashMap<>();
    private final Map<String, Integer> indices = new HashMap<>();
    private final Map<String, Event> pending = new HashMap<>();
    private final Map<String, Event> finished = new HashMap<>();
    private boolean started;
    private boolean failed;
    private boolean unknown;
    private int restored;
    private int reused;
    private ReplayKeys keys;
    private Map<String, Event> baseline = Map.of();
    private Long totalTokens = 0L;

    StudentNodeJournal(StudentRunStore store, Claim claim, WorkflowPlan plan, ObjectMapper json) {
        this.store = store;
        this.claim = claim;
        this.json = json;
        engineId = UUID.nameUUIDFromBytes(("java-dag-v1/" + claim.run().id()).getBytes(StandardCharsets.UTF_8)).toString();
        auditSteps = json.createArrayNode();
        if (plan != null) bind(plan);
        for (var event : store.history(claim)) observe(event);
    }

    void bind(WorkflowPlan plan) {
        keys = new ReplayKeys(json, plan, claim);
        baseline = store.baseline(claim);
        for (var step : plan.allSteps()) {
            steps.put(step.id(), step);
            indices.put(step.id(), steps.size());
        }
    }

    private void observe(Event event) {
        var data = event.body().path("data");
        switch (event.type()) {
            case "workflow_started" -> started = true;
            case "node_started" -> pending.put(event.node(), event);
            case "node_finished" -> {
                var began = pending.remove(event.node());
                if (began == null || !began.key().equals(event.key())) throw new IllegalStateException("节点日志不完整");
                finished.put(event.node(), event);
                String status = data.path("status").asText();
                unknown |= "unknown".equals(status);
                failed |= !"succeeded".equals(status);
                if (data.at("/execution_metadata/reused_from_run_id").isTextual()) {
                    reused++;
                } else if ((java.util.Set.of("llm", "question-classifier", "parameter-extractor").contains(data.path("node_type").asText())
                        || "model".equals(data.at("/execution_metadata/agent_phase").asText())) && totalTokens != null) {
                    var usage = data.at("/outputs/usage");
                    if (usage.hasNonNull("prompt_tokens") && usage.hasNonNull("completion_tokens")) {
                        try {
                            long count = Math.addExact(usage.path("prompt_tokens").asLong(), usage.path("completion_tokens").asLong());
                            totalTokens = Math.addExact(totalTokens, count);
                        } catch (ArithmeticException invalid) {
                            // 异常的用量不应溢出为负数，也不能导致已完成的模型操作被重新提交。
                            totalTokens = null;
                        }
                    } else totalTokens = null;
                }
            }
            default -> throw new IllegalStateException("无法识别节点日志");
        }
        if (!"workflow_started".equals(event.type())) {
            // 审计从已入库的事件生成。恢复时按原顺序重建，保留并行实例 ID 和实际执行时间。
            var step = auditSteps.addObject();
            step.setAll((ObjectNode) data);
            step.put("event", event.type());
            step.set("at", step.remove("created_at"));
        }
    }

    boolean outcomeUnknown() {
        // 启动记录先于网络请求。中断后无法判断远端是否完成或计费，连只读检索也不自动重发。
        return unknown || pending.values().stream().anyMatch(event ->
                !event.body().at("/data/execution_metadata/reused_from_run_id").isTextual()
                && (event.body().at("/data/execution_metadata/external").asBoolean()
                || switch (event.body().at("/data/node_type").asText()) {
            case "agent" -> "model".equals(event.body().at("/data/execution_metadata/agent_phase").asText());
            case "start", "template-transform", "if-else", "variable-aggregator", "end", "answer", "code",
                    "loop", "loop-start", "loop-end", "assigner", "iteration", "iteration-start", "tool", "list-operator" -> false;
            default -> true;
        }));
    }

    boolean failed() { return failed; }
    int restored() { return restored; }
    int reused() { return reused; }

    void start() {
        if (!started) emit("workflow_started", "", WorkflowPlan.ENGINE_VERSION, json.createObjectNode()
                .put("id", engineId).put("engine", WorkflowPlan.ENGINE_VERSION).put("created_at", claim.startMillis() / 1000));
    }

    @Override
    public WorkflowDag.Entry begin(WorkflowDag.Node node, String key) {
        String eventKey = keys.key(node, key);
        var previous = finished.get(node.id());
        if (previous != null) {
            if (!previous.key().equals(eventKey) || !"succeeded".equals(previous.body().at("/data/status").asText())) {
                throw new IllegalStateException("恢复节点配置或状态不一致");
            }
            restored++;
            return new WorkflowDag.Entry(key, previous.body().at("/data/outputs"));
        }
        var prior = pending.get(node.id());
        var source = baseline.get(node.id());
        boolean hit = source != null && eventKey.equals(source.key());
        if (prior == null) {
            var data = nodeData(node);
            if (hit) markReused(data);
            emit("node_started", node.id(), eventKey, data);
        } else {
            if (!prior.key().equals(eventKey) ||
                    hit != prior.body().at("/data/execution_metadata/reused_from_run_id").isTextual()) {
                throw new IllegalStateException("恢复节点配置不一致");
            }
            if (store.stopRequested(claim)) throw new StopRequested();
        }
        if (!hit) return null;
        // 模型旧样本只能沿用文本。不能把上次调用的用量再次记入本次审核和费用统计。
        JsonNode output = source.body().at("/data/outputs").deepCopy();
        if (output instanceof ObjectNode value && claim.bindings().models().containsKey(node.location().source())) {
            value.remove("usage");
        }
        return new WorkflowDag.Entry(key, output);
    }

    private void markReused(ObjectNode data) {
        data.withObject("/execution_metadata").put("reused_from_run_id", claim.run().baseRunId().toString());
    }

    @Override
    public void commit(WorkflowDag.Node node, String key, WorkflowDag.Trace trace, JsonNode output) {
        if (trace.status() == WorkflowDag.Status.REUSED && finished.containsKey(node.id())) return;
        String status = trace.status().succeeded() ? "succeeded"
                : trace.status() == WorkflowDag.Status.UNKNOWN ? "unknown" : "failed";
        var data = nodeData(node).put("status", status).put("elapsed_time", trace.elapsedMillis() / 1000.0);
        if (output != null) data.set("outputs", output);
        if (!trace.status().succeeded()) data.put("error",
                trace.problem() == null ? reason(trace.status()) : trace.hint());
        data.withObject("/execution_metadata").put("attempt", claim.attempt())
                .put("outcome", trace.status().name());
        if (trace.status() == WorkflowDag.Status.REUSED) markReused(data);
        emit("node_finished", node.id(), keys.key(node, key), data);
    }

    private String reason(WorkflowDag.Status status) {
        return switch (status) {
            case BUSY -> "节点容量已满";
            case UNSUPPORTED -> "运行端暂不支持本次配置";
            case UNKNOWN -> "节点结果未确认";
            default -> "节点执行失败，请检查输入及资源状态";
        };
    }

    private ObjectNode nodeData(WorkflowDag.Node node) {
        var location = node.location();
        String id = location.source();
        var step = steps.get(id);
        String executionId = UUID.nameUUIDFromBytes((engineId + "/" + node.id()).getBytes(StandardCharsets.UTF_8)).toString();
        var data = json.createObjectNode().put("id", executionId).put("node_id", id).put("node_type", step.type())
                .put("title", step.title()).put("index", indices.get(id)).put("created_at", System.currentTimeMillis() / 1000);
        var meta = data.putObject("execution_metadata").put("engine", WorkflowPlan.ENGINE_VERSION).put("instance", node.id());
        // 恢复判断早于重新编译，必须在派发之前区分本地表达式和外部执行。
        if (step.operation() instanceof SandboxCode
                || step.operation() instanceof ToolCatalog.Call call && ToolCatalog.external(call.tool().name())) {
            meta.put("external", true);
        }
        if ("tool".equals(location.phase())) {
            // Agent 可能同时拥有本地和远程工具。以已落库的决策为准，不能凭节点类型推断。
            var decision = finished.get(node.id().substring(0, node.id().lastIndexOf(":tool:"))
                    + ":model:" + location.turn());
            if (decision == null) throw new IllegalStateException("缺少工具调用对应的模型决策");
            var action = decision.body().at("/data/outputs/action");
            if ("read_observation".equals(action.path("type").asText())) {
                meta.put("observation_read", true).put("external", false);
            } else {
                var tool = action.path("name").asText();
                meta.put("tool", tool).put("external", ToolCatalog.external(tool));
            }
        }
        if (location.phase() != null) {
            meta.put("agent_phase", location.phase()).put("agent_step", location.turn().intValue());
        }
        if (location.owner() != null) {
            String kind = steps.get(location.owner()).type();
            data.put(kind + "_id", location.owner());
            meta.put(kind + "_id", location.owner()).put(kind + "_index", location.index().intValue());
        }
        return data;
    }

    private void emit(String type, String node, String key, ObjectNode data) {
        var event = new Event(type, node, key, envelope(type, data));
        store.append(claim, event);
        observe(event);
    }

    private ObjectNode envelope(String type, ObjectNode data) {
        return json.createObjectNode().put("event", type).put("workflow_run_id", engineId).set("data", data);
    }

    void finish(WorkflowRun.Status status, JsonNode outputs, String error) {
        var run = claim.run();
        long elapsed = Math.max(0, System.currentTimeMillis() - claim.startMillis());
        var data = json.createObjectNode().put("id", engineId).put("engine", WorkflowPlan.ENGINE_VERSION)
                .put("status", status.name().toLowerCase(java.util.Locale.ROOT)).put("elapsed_time", elapsed / 1000.0)
                .put("total_steps", finished.size()).put("restored_nodes", restored).put("reused_nodes", reused).put("attempt", claim.attempt())
                .put("created_at", claim.startMillis() / 1000).put("finished_at", System.currentTimeMillis() / 1000);
        // 只有确认成功的回答才是下一轮合法的父消息，失败事件不能推进客户端游标。
        if (claim.chat().active() && status == WorkflowRun.Status.SUCCEEDED) {
            data.put("conversation_id", claim.chat().id().toString()).put("message_id", run.id().toString())
                    .put("turn", claim.chat().turn());
        }
        if (error != null) data.put("error", error);
        if (totalTokens != null) data.put("total_tokens", totalTokens.longValue());
        data.set("outputs", outputs == null ? json.createObjectNode() : outputs);
        var summary = json.createObjectNode().put("engine", WorkflowPlan.ENGINE_VERSION).put("attempt", claim.attempt())
                .put("total_steps", finished.size()).put("restored_nodes", restored).put("reused_nodes", reused)
                .put("workflow_status", data.path("status").asText()).put("workflow_error", error);
        if (run.baseRunId() != null) {
            data.put("base_run_id", run.baseRunId().toString());
            summary.put("base_run_id", run.baseRunId().toString());
        }
        var end = auditSteps.addObject().put("event", "workflow_finished").put("status", data.path("status").asText())
                .put("at", data.path("finished_at").longValue()).put("total_steps", finished.size());
        if (error != null) end.put("error", error);
        // 本地运行的 0 与供应商未报告用量有不同含义。
        if (totalTokens != null) {
            summary.put("total_tokens", totalTokens.longValue());
            end.put("total_tokens", totalTokens.longValue());
        }
        var logs = json.createObjectNode();
        logs.set("steps", auditSteps);
        logs.set("summary", summary);
        var trace = new ExecutionTraceDTO();
        trace.setId(run.id());
        trace.setRunId(engineId);
        trace.setUserId(run.userId());
        trace.setTaskId(run.taskId());
        trace.setTaskVersionId(run.taskVersionId());
        trace.setWorkflowId(run.progressId());
        trace.setExecutionMode(run.executionMode());
        if (claim.chat().active()) trace.setConversationId(claim.chat().id().toString());
        trace.setDurationMs(elapsed);
        trace.setStatus(status.name());
        trace.setInputs(json.valueToTree(claim.inputs()));
        trace.setOutputs(data.path("outputs"));
        trace.setParsedLogs(logs);
        store.finish(claim, status, envelope("workflow_finished", data), trace);
    }
}
