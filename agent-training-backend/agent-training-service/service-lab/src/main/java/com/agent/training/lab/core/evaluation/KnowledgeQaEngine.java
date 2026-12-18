package com.agent.training.lab.core.evaluation;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.common.workflow.plan.TrajectorySpec;
import com.agent.training.common.workflow.plan.PracticeWorld;
import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.lab.common.runtime.student.AgentEvidence;
import com.agent.training.lab.common.runtime.student.GradingUsage;
import com.agent.training.task.dto.PracticeProblem;
import com.agent.training.task.dto.GenericGradingConfig.Turn;
import com.agent.training.lab.common.runtime.student.Conversation;
import java.util.List;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class KnowledgeQaEngine {
    private final ObjectMapper mapper;
    private final StudentWorkflowEngine student;
    private final NodeCapabilities direct;

    String judge(UUID actor, UUID id, String provider, String name, Long revision, String instruction, String data,
                 OutputContract contract) {
        // 原卷可能超过学生图的单字段上限。固定裁判只接收两条消息，不能执行工具或学生代码。
        var model = new PlatformModelBinding(id, "llm", provider, name, revision);
        try {
            return direct.complete(actor, model, java.util.List.of(
                    new NodeCapabilities.Message("system", instruction), new NodeCapabilities.Message("user", data)),
                    Map.of("temperature", 0.1, "max_tokens", Math.max(1200, contract.codes().size() * 320)),
                    Workload.GRADING, contract).text();
        } catch (com.agent.training.lab.common.runtime.dag.WorkflowDag.NodeFailure failure) {
            if (failure.status() == com.agent.training.lab.common.runtime.dag.WorkflowDag.Status.BUSY) {
                throw new MeetingNotesEvaluationRunner.CapacityUnavailable();
            }
            throw failure;
        }
    }

    record CaseAttempt(UUID submissionId, int index, UUID token, StudentWorkflowEngine.Bindings bindings, PracticeWorld world,
                       PracticeProblem.Settings limits, boolean replay, List<Turn> dialogue) {
        CaseAttempt dialogue(List<Turn> exchanges) {
            return new CaseAttempt(submissionId,index,token,bindings,world,limits,replay,exchanges);
        }
        CaseAttempt(UUID submissionId, int index, UUID token, StudentWorkflowEngine.Bindings bindings) {
            this(submissionId, index, token, bindings, null, null, false, List.of());
        }

        CaseAttempt in(PracticeWorld scene) {
            return new CaseAttempt(submissionId, index, token, bindings, scene, limits, replay, dialogue);
        }

        CaseAttempt practice(PracticeProblem.Settings settings, boolean sample) {
            return new CaseAttempt(submissionId, index, token, bindings, world, settings, sample, dialogue);
        }

        static CaseAttempt preview() { return new CaseAttempt(null, 0, UUID.randomUUID(), null); }

        UUID runId(UUID user, UUID task) {
            // 使用派生 ID 区分每次回放，数据库写回令牌不外传。
            return UUID.nameUUIDFromBytes((token + "/" + user + "/" + task).getBytes(StandardCharsets.UTF_8));
        }
    }

    record Result(JsonNode terminal, JsonNode retrieval) {
        boolean succeeded() {
            return terminal != null && "succeeded".equalsIgnoreCase(terminal.path("status").asText());
        }

        String output(String field) {
            return terminal == null ? null : terminal.path("outputs").path(field).textValue();
        }
    }

    record EvidenceResult(JsonNode terminal, Map<String, JsonNode> retrievals, Map<String, AgentEvidence> agents,
                          GradingUsage.Snapshot usage, java.util.List<GradingUsage.Observed> receipts) {
        EvidenceResult(JsonNode terminal, Map<String, JsonNode> retrievals, Map<String, AgentEvidence> agents,
                       GradingUsage.Snapshot usage) {
            this(terminal, retrievals, agents, usage, java.util.List.of());
        }
        EvidenceResult(JsonNode terminal, Map<String, JsonNode> retrievals, Map<String, AgentEvidence> agents) {
            this(terminal, retrievals, agents, null);
        }

        boolean succeeded() {
            return terminal != null && "succeeded".equalsIgnoreCase(terminal.path("status").asText());
        }
    }

    Result execute(Map<String, Object> graph, Map<String, String> inputs, UUID user, UUID task,
                   String retrievalNode, Duration timeout, CaseAttempt attempt) {
        var result = executeWithEvidence(graph, inputs, user, task,
                retrievalNode == null ? Set.of() : Set.of(retrievalNode), timeout, attempt, Map.of());
        return new Result(result.terminal(), retrievalNode == null ? null : result.retrievals().get(retrievalNode));
    }

    EvidenceResult executeWithEvidence(Map<String, Object> graph, Map<String, String> inputs, UUID user, UUID task,
                                       Set<String> retrievalNodes, Duration timeout, CaseAttempt attempt,
                                       Map<String, TrajectorySpec> rules) {
        // 隐藏问题、检索证据和模型输出绝不进入学员可订阅的运行事件。
        var prepared = student.prepare(user, graph, inputs);
        if (attempt.submissionId() != null && !prepared.bindings().equals(attempt.bindings())) {
            throw new IllegalStateException("交卷后资源版本已变化");
        }
        var usage = new GradingUsage(prepared.plan(), attempt.limits(), attempt.replay());
        String scope=attempt.runId(user,task).toString();
        long deadline=System.nanoTime()+timeout.toNanos();
        if(!attempt.dialogue().isEmpty()) {
            var history=new java.util.ArrayList<Conversation.Pair>();
            String key=inputs.keySet().iterator().next();
            for(var turn:attempt.dialogue()) {
                int exchange=history.size()+1;
                usage.exchange(exchange);
                var bound=prepared.plan().bind(mapper.valueToTree(Map.of(key,turn.question())));
                var round=new StudentWorkflowEngine.Prepared(prepared.plan(),bound,prepared.bindings(),
                        List.copyOf(history),prepared.workload());
                var result=student.executeGrading(user,round,scope+"/turn/"+exchange,
                        Duration.ofNanos(Math.max(1,deadline-System.nanoTime())),rules,usage,attempt.world());
                var terminal=result.output(prepared.plan().endId());
                if(terminal==null) return new EvidenceResult(null,Map.of(),Map.of(),usage.snapshot());
                var answer=terminal.path("answer");
                if(!answer.isTextual() || turn.expected()!=null && !turn.expected().strip().equals(answer.asText().strip()))
                    usage.mismatch(exchange);
                // 只使用学生图的真实回答建立下一轮上下文。教师预期值不会流入提示词。
                history.add(0,new Conversation.Pair(turn.question(),answer.asText()));
            }
            usage.exchange(history.size()+1);
            prepared=new StudentWorkflowEngine.Prepared(prepared.plan(),prepared.inputs(),prepared.bindings(),
                    List.copyOf(history),prepared.workload());
            timeout=Duration.ofNanos(Math.max(1,deadline-System.nanoTime()));
        }
        var result = student.executeGrading(user, prepared, scope, timeout, rules, usage, attempt.world());
        var metrics = usage.snapshot();
        var outputs = result.output(prepared.plan().endId());
        if (outputs == null) return new EvidenceResult(null, Map.of(), Map.of(), metrics);
        student.verify(user, prepared);
        var evidence = new LinkedHashMap<String, JsonNode>();
        for (String id : retrievalNodes) {
            var output = result.output(id);
            if (output != null) evidence.put(id, output);
        }
        var agents = new LinkedHashMap<String, AgentEvidence>();
        rules.keySet().forEach(id -> agents.put(id, AgentEvidence.from(result, id)));
        return new EvidenceResult(mapper.createObjectNode().put("status", "succeeded").set("outputs", outputs),
                Map.copyOf(evidence), Map.copyOf(agents), metrics, usage.receipts());
    }
}
