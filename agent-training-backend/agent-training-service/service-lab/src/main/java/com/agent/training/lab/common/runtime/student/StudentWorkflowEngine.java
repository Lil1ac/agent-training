package com.agent.training.lab.common.runtime.student;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.common.workflow.plan.TrajectorySpec;
import com.agent.training.common.workflow.plan.PracticeWorld;
import com.agent.training.common.workflow.plan.Conditions;
import com.agent.training.common.workflow.plan.ContainerPlan;
import com.agent.training.common.workflow.plan.ListSelection;
import com.agent.training.common.workflow.plan.NumericExpression;
import com.agent.training.common.workflow.plan.SandboxCode;
import com.agent.training.common.workflow.plan.StructuredModel;
import com.agent.training.common.workflow.plan.ToolCatalog;
import com.agent.training.common.workflow.plan.WorkflowCompiler;
import com.agent.training.common.workflow.plan.WorkflowPlan;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.dag.NodeJournal;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.concurrent.CustomizableThreadFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static com.agent.training.common.workflow.plan.WorkflowPlan.*;
import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** Student 图与隐藏用例共享编译、绑定和执行。运行单、事件和评测材料由各自的调用方隔离。 */
@Component
@RequiredArgsConstructor(onConstructor_ = @org.springframework.beans.factory.annotation.Autowired)
public class StudentWorkflowEngine implements AutoCloseable {

    private final ObjectMapper json;
    private final PlatformModelClient models;
    private final KnowledgeAccessClient knowledge;
    private final WorkflowResourceAuthorization access;
    private final NodeCapabilities nodes;
    private final HttpNodeRegistry endpoints;
    private final CodeSandbox sandbox;
    private final McpToolRegistry tools;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(16, 16, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(48), new CustomizableThreadFactory("student-node-"));

    public StudentWorkflowEngine(ObjectMapper json, PlatformModelClient models, KnowledgeAccessClient knowledge,
                                 WorkflowResourceAuthorization access, NodeCapabilities nodes) {
        this(json, models, knowledge, access, nodes, new HttpNodeRegistry());
    }

    StudentWorkflowEngine(ObjectMapper json, PlatformModelClient models, KnowledgeAccessClient knowledge,
                          WorkflowResourceAuthorization access, NodeCapabilities nodes, HttpNodeRegistry endpoints) {
        this(json, models, knowledge, access, nodes, endpoints, new CodeSandbox("", "", "1"), new McpToolRegistry());
    }

    public record Bindings(Map<String, PlatformModelBinding> models, Map<UUID, String> corpora,
                           Map<String, String> endpoints) {
        public Bindings(Map<String, PlatformModelBinding> models, Map<UUID, String> corpora) {
            this(models, corpora, Map.of());
        }
        public Bindings {
            models = Map.copyOf(models);
            corpora = Map.copyOf(corpora);
            // 保留序列化字段 endpoints，现用于按节点冻结 HTTP、脚本、工具和单篇文档的修订。
            endpoints = endpoints == null ? Map.of() : Map.copyOf(endpoints);
        }
    }

    public record Prepared(WorkflowPlan plan, ObjectNode inputs, Bindings bindings, List<Conversation.Pair> history,
                           Workload workload) {
        Prepared forGrading() { return new Prepared(plan, inputs, bindings, history, Workload.GRADING); }
    }

    public Prepared prepare(UUID actor, Map<String, Object> graph, Map<String, ?> inputs) {
        return prepare(actor, graph, inputs, false, List.of());
    }

    /** 只有公开运行入口接受不透明附件 ID。入队后引擎重绑已冻结的纯文本，不再访问短期附件。 */
    public Prepared prepareAdmission(UUID actor, UUID task, Map<String, Object> graph,
                                     Map<String, Object> inputs, boolean chat) {
        var plan = chat ? WorkflowCompiler.compileChat(json.valueToTree(graph)) : WorkflowCompiler.compile(json.valueToTree(graph));
        for (var field : ((Start) plan.steps().get(0).operation()).variables()) {
            if (!field.attachment() || !inputs.containsKey(field.name())) continue;
            Object value = inputs.get(field.name());
            if (!(value instanceof Map<?, ?> ref) || ref.size() != 1 || !(ref.get("attachmentId") instanceof String raw)
                    || raw.length() != 36) {
                throw new IllegalArgumentException("请使用本任务上传的单文件附件");
            }
            UUID id;
            try { id = UUID.fromString(raw); }
            catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("附件编号无效"); }
            if (!id.toString().equalsIgnoreCase(raw)) throw new IllegalArgumentException("附件编号无效");
            inputs.put(field.name(), nodes.attachment(actor, task, id));
        }
        return new Prepared(plan, plan.bind(json.valueToTree(inputs)), resolve(actor, plan), List.of(), Workload.INTERACTIVE);
    }

    public Prepared prepareChat(UUID actor, Map<String, Object> graph, Map<String, ?> inputs) {
        return prepare(actor, graph, inputs, true, List.of());
    }

    Prepared prepare(UUID actor, Map<String, Object> graph, Map<String, ?> inputs,
                     boolean chat, List<Conversation.Pair> history) {
        var plan = chat ? WorkflowCompiler.compileChat(json.valueToTree(graph)) : WorkflowCompiler.compile(json.valueToTree(graph));
        var bound = plan.bind(json.valueToTree(inputs));
        return new Prepared(plan, bound, resolve(actor, plan), List.copyOf(history), Workload.INTERACTIVE);
    }

    public void verify(UUID actor, Prepared prepared) {
        if (!prepared.bindings().equals(resolve(actor, prepared.plan()))) {
            throw new IllegalArgumentException("模型、知识库或端点版本已经变化，请重新运行");
        }
    }

    private Bindings resolve(UUID actor, WorkflowPlan plan) {
        var byNode = new HashMap<String, PlatformModelBinding>();
        var corpora = new HashMap<UUID, String>();
        var documents = new HashMap<Document, String>();
        var revisions = new HashMap<String, String>();
        bindTools(plan).forEach((id, allowed) -> {
            if (allowed.revision() != null) revisions.put(id, allowed.revision());
        });
        record ModelName(String provider, String name) {}
        var available = new HashMap<ModelName, PlatformModelBinding>();
        for (var step : plan.allSteps()) {
            var op = step.operation() instanceof Agent agent ? agent.chat()
                    : step.operation() instanceof StructuredModel structured ? structured.chat() : step.operation();
            if (op instanceof Http request) {
                revisions.put(step.id(), endpoints.resolve(request).revision());
            } else if (op instanceof SandboxCode code) {
                revisions.put(step.id(), sandbox.resolve(code));
            } else if (op instanceof Chat chat) {
                var name = new ModelName(chat.provider(), chat.model());
                byNode.put(step.id(), available.computeIfAbsent(name, ignored -> resolveModel(chat)));
            } else if (step.operation() instanceof Document document) {
                revisions.put(step.id(), documents.computeIfAbsent(document, selected -> documentRevision(actor, selected)));
            } else if (step.operation() instanceof Retrieval retrieval) {
                corpora.computeIfAbsent(retrieval.dataset(), id -> revision(actor, id));
                if (retrieval.reranker() != null) {
                    var ranker = models.resolve("rerank", retrieval.reranker());
                    if (ranker == null || !retrieval.reranker().equals(ranker.id())
                            || !"rerank".equals(ranker.type()) || ranker.revision() == null) {
                        throw new IllegalArgumentException("请选择平台可用的重排模型");
                    }
                    byNode.put(step.id(), ranker);
                }
            }
        }
        return new Bindings(byNode, corpora, revisions);
    }

    private Map<String, McpToolRegistry.Bound> bindTools(WorkflowPlan plan) {
        return bindTools(plan, null, null);
    }

    private Map<String, McpToolRegistry.Bound> bindTools(WorkflowPlan plan, Map<String, TrajectorySpec> grading, PracticeWorld world) {
        var bound = new HashMap<String, McpToolRegistry.Bound>();
        for (var step : plan.allSteps()) {
            if (step.operation() instanceof Agent agent) {
                bound.put(step.id(), grading == null ? tools.bind(agent.tools())
                        : tools.grading(agent.tools(), grading.get(step.id()), world));
            } else if (step.operation() instanceof ToolCatalog.Call call) {
                String name = call.tool().name();
                var allowed = grading == null ? tools.bind(List.of(name)) : tools.grading(List.of(name), null, world);
                if (!allowed.signature(name).inputs().equals(call.tool().inputs())) {
                    throw new IllegalArgumentException("参数与平台工具签名不一致，请重新选择工具或更新参数");
                }
                bound.put(step.id(), allowed);
            }
        }
        return Map.copyOf(bound);
    }

    private PlatformModelBinding resolveModel(Chat chat) {
        var model = models.resolveChat(chat.provider(), chat.model());
        if (model == null || model.id() == null || model.revision() == null || !"llm".equals(model.type())
                || !chat.provider().equals(model.provider()) || !chat.model().equals(model.model())) {
            throw new IllegalArgumentException("请选择平台目录中同步完成的对话模型");
        }
        return model;
    }

    private String documentRevision(UUID actor, Document document) {
        access.authorizeDataset(actor, document.dataset());
        var response = knowledge.getWorkflowDocumentRevision(document.dataset(), document.document(), actor);
        if (response == null || response.getCode() != 200 || response.getData() == null
                || !response.getData().matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("请选择可读取且已完成索引的文档");
        }
        return response.getData();
    }

    private String revision(UUID actor, UUID dataset) {
        access.authorizeDataset(actor, dataset);
        String revision = knowledge.getWorkflowRevision(dataset, actor);
        if (revision == null || revision.isBlank()) throw new IllegalArgumentException("请选择索引就绪且可读取的知识库");
        return revision;
    }

    public Result execute(UUID actor, Prepared prepared, String scope, Duration budget, NodeJournal journal) {
        return execute(actor, prepared, scope, budget, journal, bindTools(prepared.plan()));
    }

    public Result executeGrading(UUID actor, Prepared prepared, String scope, Duration budget,
                                 Map<String, TrajectorySpec> rules) {
        return executeGrading(actor, prepared, scope, budget, rules, null);
    }

    public Result executeGrading(UUID actor, Prepared prepared, String scope, Duration budget,
                                 Map<String, TrajectorySpec> rules, GradingUsage usage) {
        return executeGrading(actor, prepared, scope, budget, rules, usage, null);
    }

    public Result executeGrading(UUID actor, Prepared prepared, String scope, Duration budget,
                                 Map<String, TrajectorySpec> rules, GradingUsage usage, PracticeWorld world) {
        // 隐藏题只在当前调用的私有结果中取证，不向学生的日志、检查点或 SSE 写入事件。
        for (var step : prepared.plan().allSteps()) {
            if (step.operation() instanceof Http || step.operation() instanceof SandboxCode
                    || step.operation() instanceof Document) throw new IllegalArgumentException("隐藏评测不支持此节点");
        }
        var allowed = bindTools(prepared.plan(), Map.copyOf(rules), world);
        allowed.values().forEach(binding -> binding.observe(usage));
        return execute(actor, prepared.forGrading(), scope, budget, usage == null ? NodeJournal.NONE : usage, allowed);
    }

    private Result execute(UUID actor, Prepared prepared, String scope, Duration budget, NodeJournal journal,
                           Map<String, McpToolRegistry.Bound> allowed) {
        allowed.forEach((id, set) -> {
            if (!java.util.Objects.equals(set.revision(), prepared.bindings().endpoints().get(id))) {
                throw new IllegalArgumentException("运行期间工具配置发生变化");
            }
        });
        var turns = new AgentTurns(json, (id, chat, messages) ->
                complete(actor, prepared, id, chat, messages, OutputContract.OBJECT), allowed, prepared.history());
        var dag = new StudentProgram(scope, (step, inputs) -> invoke(actor, prepared, step, inputs, allowed.get(step.id())), turns);
        return dag.expand(prepared.plan()).run(workers, scope, null, budget, journal);
    }

    private JsonNode invoke(UUID actor, Prepared prepared, Step step, Map<String, JsonNode> upstream,
                            McpToolRegistry.Bound allowed) {
        try {
            var operation = step.operation();
            if (operation instanceof Start) return prepared.inputs().deepCopy();
            if (operation instanceof Http request) {
                return endpoints.execute(request, prepared.bindings().endpoints().get(step.id()), upstream);
            }
            if (operation instanceof SandboxCode code) {
                return sandbox.execute(json, code, prepared.bindings().endpoints().get(step.id()), upstream);
            }
            if (operation instanceof NumericExpression expression) {
                return json.createObjectNode().put("result", expression.evaluate(upstream));
            }
            if (operation instanceof Answer answer) {
                return json.createObjectNode().put("answer", answer.body().render(upstream));
            }
            if (operation instanceof Document document) {
                UUID dataset = document.dataset();
                String bound = prepared.bindings().endpoints().get(step.id());
                if (!documentRevision(actor, document).equals(bound)) throw new NodeFailure(Status.FAILED);
                String content = nodes.document(actor, dataset, document.document(), bound);
                if (content == null || content.isBlank() || content.length() > 64000) throw new NodeFailure(Status.FAILED);
                return json.createObjectNode().put("text", content);
            }
            if (operation instanceof ListSelection list) return list.select(upstream);
            if (operation instanceof StructuredModel structured) {
                var chat = structured.chat();
                if (chat.prompts().get(1).body().render(upstream).isBlank()) throw new NodeFailure(Status.FAILED);
                var completion = complete(actor, prepared, step.id(), chat, upstream, OutputContract.OBJECT);
                var text = completion.path("text").textValue();
                if (text.length() > 16000) throw new NodeFailure(Status.FAILED);
                var response = structured.validate(json.reader()
                        .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                        .with(com.fasterxml.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                        .readTree(text));
                return response.set("usage", completion.get("usage"));
            }
            if (operation instanceof ToolCatalog.Call call) return allowed.invoke(call.tool().name(), call.values(upstream));
            if (operation instanceof ContainerPlan.Assign assign) return assign.evaluate(upstream);
            if (operation == ContainerPlan.Marker.BREAK) return json.createObjectNode().put("break", true);
            if (operation instanceof Conditions.Choice choice) {
                return json.createObjectNode().put("branch", choice.select(upstream));
            }
            if (operation instanceof Merge merge) {
                return json.createObjectNode().set("output", merge.select(upstream));
            }
            if (operation instanceof Template template) {
                return json.createObjectNode().put("output", template.body().render(upstream));
            }
            if (operation instanceof Retrieval retrieval) {
                return search(actor, prepared, step.id(), retrieval, retrieval.query().read(upstream).asText());
            }
            if (operation instanceof Chat chat) {
                return complete(actor, prepared, step.id(), chat, upstream, OutputContract.TEXT);
            }
            var output = json.createObjectNode();
            ((End) operation).outputs().forEach((key, ref) -> output.set(key, ref.read(upstream)));
            if (json.writeValueAsBytes(output).length > 1024 * 1024) throw new NodeFailure(Status.FAILED);
            return output;
        } catch (IllegalArgumentException | com.fasterxml.jackson.core.JsonProcessingException invalid) {
            throw new NodeFailure(Status.FAILED);
        }
    }

    private ObjectNode search(UUID actor, Prepared prepared, String stepId, Retrieval query, String question) {
        var dataset = query.dataset();
        if (question.isBlank() || question.codePointCount(0, question.length()) > 2000
                || !revision(actor, dataset).equals(prepared.bindings().corpora().get(dataset))) {
            throw new NodeFailure(Status.FAILED);
        }
        var method = NodeCapabilities.Search.valueOf(query.method());
        var reranker = prepared.bindings().models().get(stepId);
        if (query.reranker() != null && (reranker == null || !query.reranker().equals(reranker.id()))) {
            throw new NodeFailure(Status.FAILED);
        }
        var hits = nodes.search(actor, dataset, method, question, query.topK(), reranker,
                prepared.bindings().corpora().get(dataset), prepared.workload());
        if (hits == null || hits.size() > query.topK() || !revision(actor, dataset).equals(prepared.bindings().corpora().get(dataset))) {
            throw new NodeFailure(Status.FAILED);
        }
        var output = json.createObjectNode();
        var passages = output.putArray("result");
        for (var hit : hits) {
            if (hit == null || !dataset.equals(hit.datasetId()) || hit.documentId() == null || hit.segmentId() == null
                    || hit.text() == null || hit.text().isBlank() || hit.text().length() > 4000) {
                throw new NodeFailure(Status.FAILED);
            }
            passages.addObject().put("content", hit.text()).putObject("metadata").put("dataset_id", dataset.toString())
                    .put("document_id", hit.documentId().toString()).put("segment_id", hit.segmentId().toString());
        }
        return output;
    }

    private ObjectNode complete(UUID actor, Prepared prepared, String id, Chat chat,
                                Map<String, JsonNode> upstream, OutputContract contract) {
        var messages = chat.prompts().stream().map(prompt ->
                new NodeCapabilities.Message(prompt.role(), prompt.body().render(upstream)))
                .filter(message -> !message.content().isBlank()).toList();
        // 分类与提取的历史窗口固定为 0。Agent 在生成消息时单独计入历史预算。
        messages = Conversation.withHistory(prepared.history(), messages, chat.historyTurns());
        return complete(actor, prepared, id, chat, messages, contract);
    }

    private ObjectNode complete(UUID actor, Prepared prepared, String id, Chat chat,
                                java.util.List<NodeCapabilities.Message> messages, OutputContract contract) {
        var model = prepared.bindings().models().get(id);
        if (messages.isEmpty() || messages.stream().mapToInt(m -> m.content().length()).sum() > 64000
                || !resolveModel(chat).equals(model)) throw new NodeFailure(Status.FAILED);
        var answer = nodes.complete(actor, model, messages, chat.parameters(), prepared.workload(), contract);
        if (answer == null || answer.text() == null || answer.text().isBlank() || answer.text().length() > 64000) {
            throw new NodeFailure(Status.UNKNOWN);
        }
        var output = json.createObjectNode().put("text", answer.text());
        var usage = output.putObject("usage");
        if (answer.inputTokens() != null) usage.put("prompt_tokens", answer.inputTokens());
        if (answer.outputTokens() != null) usage.put("completion_tokens", answer.outputTokens());
        return output;
    }

    @PreDestroy
    public void close() { workers.shutdownNow(); }
}
