package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.GenericGradingPreview;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.mapper.TaskRepositoryMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.agent.training.task.service.TaskConfigImportService.require;
import static com.agent.training.task.service.TaskConfigImportService.requiredText;

@Service
@RequiredArgsConstructor
public class GenericGradingService {
    private static final Set<String> INPUT_TYPES = Set.of("text-input", "paragraph");
    private static final Set<String> OUTPUT_TYPES = Set.of("string", "number", "boolean", "object", "array",
            "array[string]", "array[number]", "array[object]", "array[boolean]");
    private static final Pattern NODE_ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");
    private static final Pattern FIELD_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_-]{0,63}");

    private final TaskRepositoryMapper tasks;
    private final TaskConverter converter;
    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final KnowledgeAccessClient knowledge;
    private final PlatformModelClient models;

    public record Prepared(GenericGradingDraft draft, GenericGradingConfig pinned) {}

    public GenericGradingDraft getDraft(UUID taskId) {
        var configs = jdbc.query("""
                SELECT generic_grading FROM task_repository WHERE id=:id AND deleted=0
                """, Map.of("id", taskId), (row, index) -> read(row.getString("generic_grading"),
                GenericGradingDraft.class, GenericGradingDraft.disabled()));
        if (configs.isEmpty()) throw new BusinessException("task_not_found", "任务不存在");
        return configs.get(0);
    }

    @Transactional
    public GenericGradingDraft saveDraft(UUID taskId, JsonNode body) {
        GenericGradingDraft draft = GenericGradingDraft.validate(body);
        var task = tasks.selectOne(new QueryWrapper<TaskRepository>().eq("id", taskId).last("FOR UPDATE"));
        if (task == null) throw new BusinessException("task_not_found", "任务不存在");
        if (draft.enabled()) validateTask(converter.toDTO(task), draft);
        jdbc.update("""
                UPDATE task_repository SET generic_grading=CAST(:config AS jsonb), updated_at=CURRENT_TIMESTAMP
                WHERE id=:id AND deleted=0
                """, Map.of("id", taskId, "config", serialize(draft)));
        return draft;
    }

    public GenericGradingConfig getVersion(UUID taskId, UUID versionId) {
        var configs = jdbc.query("""
                SELECT generic_grading FROM task_publication WHERE task_id=:taskId AND id=:id
                """, Map.of("taskId", taskId, "id", versionId), (row, index) -> read(row.getString("generic_grading"),
                GenericGradingConfig.class, GenericGradingConfig.disabled()));
        if (configs.isEmpty()) throw new BusinessException("task_version_not_found", "任务发布版本不存在");
        return configs.get(0);
    }

    public record CaseProof(int index, String name, boolean sample, String status, String checkedAt) {}
    public record Verification(List<CaseProof> draft, List<CaseProof> published, boolean sameChecks) {}

    /** 只核对现存凭据，不准备试评请求，也不调用模型。发布时仍在短事务内重新核对。 */
    public Verification verification(UUID taskId) {
        var task = tasks.selectById(taskId);
        if (task == null) throw new BusinessException("task_not_found", "任务不存在");
        var prepared = preparePublication(taskId);
        require(prepared.draft().practice()!=null && prepared.draft().enabled(), "请先保存题库题目和用例");
        var dto = converter.toDTO(task);
        var current = forPublication(dto, prepared.draft(), prepared);
        JsonNode reference = mapper.valueToTree(dto.getReferenceGraph());
        var snapshots = jdbc.query("""
                SELECT t.practice_trials, p.snapshot -> 'referenceGraph', p.generic_grading
                  FROM task_repository t
                  LEFT JOIN task_publication p ON p.task_id=t.id AND p.id=t.published_version_id
                         AND t.publish_status='PUBLISHED'
                 WHERE t.id=:id AND t.deleted=0
                """, Map.of("id", taskId), (rs,i) -> {
            var receipts = read(rs.getString(1),JsonNode.class,mapper.createObjectNode());
            var liveGraph = read(rs.getString(2),JsonNode.class,mapper.createObjectNode());
            var live = read(rs.getString(3),GenericGradingConfig.class,GenericGradingConfig.disabled());
            var draftKeys = current.cases().stream().map(test ->
                    PracticeTrials.digest(mapper, reference, current, test)).toList();
            List<String> liveKeys = live.practice()==null ? List.of() : live.cases().stream().map(test ->
                    PracticeTrials.digest(mapper, liveGraph, live, test)).toList();
            return new Verification(proofs(current, draftKeys, receipts), proofs(live, liveKeys, receipts),
                    draftKeys.equals(liveKeys));
        });
        if (snapshots.isEmpty()) throw new BusinessException("task_not_found","任务不存在");
        return snapshots.get(0);
    }

    private static List<CaseProof> proofs(GenericGradingConfig config, List<String> keys, JsonNode receipts) {
        return java.util.stream.IntStream.range(0, keys.size()).mapToObj(i -> {
            var test = config.cases().get(i);
            var record = receipts.path(keys.get(i));
            String status = record.isMissingNode() ? "UNTESTED" : !record.has("passed") ? "UNKNOWN"
                    : record.path("passed").asBoolean() ? "PASSED" : "NOT_PASSED";
            return new CaseProof(i, test.name(), test.sample()!=null, status, record.path("time").asText(null));
        }).toList();
    }

    public Prepared preparePublication(UUID taskId) {
        GenericGradingDraft draft = getDraft(taskId);
        if (!draft.enabled()) return new Prepared(draft, GenericGradingConfig.disabled());
        // 远程服务只在发布事务外查询。落库前持行锁再次核对草稿。
        return new Prepared(draft, pinResources(draft));
    }

    public GenericGradingPreview preparePreview(UUID taskId, GenericGradingPreview.Request request) {
        require(request != null && request.testCase() != null, "请填写要试评的用例");
        // 编辑器只提交当前用例。参考图来自 Task 草稿，其他尚未填写的用例不参与试判。
        var config = mapper.createObjectNode().put("enabled", true);
        config.set("datasetId", mapper.valueToTree(request.datasetId()));
        config.set("judgeModelId", mapper.valueToTree(request.judgeModelId()));
        config.putArray("cases").add(request.testCase());
        if (request.practice() != null) config.set("practice", request.practice());
        GenericGradingDraft draft = GenericGradingDraft.validate(config, true);
        var task = tasks.selectById(taskId);
        if (task == null) throw new BusinessException("task_not_found", "任务不存在");
        var current = converter.toDTO(task);
        JsonNode reference = validateTask(current, draft, true);
        // 试评只取教师已保存的两张图。客户端不能提供第三张图绕过对工作流和资料的校验。
        if (request.useTemplate()) {
            require(draft.practice() != null, "只有题库支持单独试评学生起始图");
            reference = mapper.valueToTree(current.getTemplateGraph());
        }
        Map<String, Object> graph = mapper.convertValue(reference, new TypeReference<>() {});
        var pinned = pinResources(draft);
        // 只有已保存的教师参考图可以产生发布凭据。学生起始图和非 OJ 试判不影响发布。
        var receipt = request.useTemplate() || pinned.practice() == null ? null :
                PracticeTrials.begin(jdbc, taskId, PracticeTrials.digest(mapper, reference, pinned, pinned.cases().get(0)));
        return new GenericGradingPreview(graph, pinned, receipt);
    }

    public void completeTrial(UUID taskId, GenericGradingPreview.Completion result) {
        PracticeTrials.finish(jdbc, taskId, result);
    }

    GenericGradingConfig pinResources(GenericGradingDraft draft) {
        String revision = draft.datasetId() == null ? null : knowledge.getGradingCorpusRevision(draft.datasetId());
        require(draft.datasetId() == null || revision != null && !revision.isBlank(), "所选判题资料尚未就绪");
        boolean semantic = draft.usesJudge();
        var judge = semantic ? models.resolveLlm(draft.judgeModelId()) : null;
        require(!semantic || judge != null && draft.judgeModelId().equals(judge.id())
                        && judge.provider() != null && !judge.provider().isBlank()
                        && judge.model() != null && !judge.model().isBlank() && judge.revision() != null,
                "请选择资源目录中可用的聊天模型作为判题模型");
        return new GenericGradingConfig(1, true, draft.datasetId(), draft.judgeModelId(), draft.cases(),
                revision, judge == null ? null : judge.provider(), judge == null ? null : judge.model(),
                judge == null ? null : judge.revision(), draft.practice());
    }

    GenericGradingConfig forPublication(TaskDTO task, GenericGradingDraft draft, Prepared prepared) {
        if (!draft.enabled()) return GenericGradingConfig.disabled();
        if (prepared == null || !draft.equals(prepared.draft())) {
            throw new BusinessException(409, "通用判题草稿已变更，请重新发布以确认资料和模型版本");
        }
        JsonNode reference = validateTask(task, draft);
        task.setReferenceGraph(mapper.convertValue(reference, new TypeReference<>() {}));
        return prepared.pinned();
    }

    record TrialSnapshot(JsonNode reference, GenericGradingDraft grading) {}

    /** 受理和修正只在短事务内读本地草稿。资源版本由后台在事务外另行锁定。 */
    TrialSnapshot freezeTrial(UUID id, JsonNode candidate) {
        var task = tasks.selectOne(new QueryWrapper<TaskRepository>().eq("id", id).last("FOR UPDATE"));
        require(task != null, "题目不存在或已删除");
        var draft = getDraft(id);
        require(draft.enabled() && draft.practice() != null, "请先保存题库题目和完整用例");
        var dto = converter.toDTO(task);
        if (candidate != null) dto.setReferenceGraph(mapper.convertValue(candidate, new TypeReference<>() {}));
        return new TrialSnapshot(validateTask(dto, draft), draft);
    }

    String serialize(Object config) {
        try {
            return mapper.writeValueAsString(config);
        } catch (JsonProcessingException error) {
            throw new BusinessException("bad_task_json", "通用判题配置序列化失败");
        }
    }

    private <T> T read(String json, Class<T> type, T absent) {
        if (json == null) return absent;
        try {
            return mapper.readValue(json, type);
        } catch (JsonProcessingException error) {
            throw new BusinessException("bad_task_snapshot", "通用判题配置无法读取");
        }
    }

    JsonNode validateTask(TaskDTO task, GenericGradingDraft draft) {
        return validateTask(task, draft, false);
    }

    private JsonNode validateTask(TaskDTO task, GenericGradingDraft draft, boolean preview) {
        require("workflow".equals(task.getWorkflowMode()), "通用判题目前只支持普通工作流");
        JsonNode protocol = mapper.valueToTree(task.getStandardStepProtocol());
        require(preview || draft.practice() != null || "STANDARD".equals(protocol.path("mode").asText()) && protocol.path("steps").isArray()
                        && !protocol.path("steps").isEmpty(), "通用判题需要配置标准演练步骤，或开启 OJ 题库");
        String dataset = draft.datasetId() == null ? null : draft.datasetId().toString();
        JsonNode reference = mapper.valueToTree(task.getReferenceGraph());
        TaskConfigGraph answer = readGraph(reference, true, dataset);
        TaskConfigGraph template = readGraph(mapper.valueToTree(task.getTemplateGraph()), false, dataset);
        // 带标准步骤的任务仍按步骤中的节点和端口核对，独立 OJ 题只约定输入。
        if (draft.practice() != null && protocol.path("steps").isEmpty()) template.requireSameInputs(answer);
        else template.requireSubgraphOf(answer);
        answer.validateReferences();
        template.validateReferences();
        // 公开题解图是教师单独选定的教学副本。参考答案、私有规则和隐藏用例不自动投影。
        if (draft.practice() != null && draft.practice().solutionGraph() != null) {
            var example = draft.practice().solutionGraph();
            require(example.isObject() && example.path("graph").isObject() && example.toString().length() <= 200_000,
                    "公开题解画布格式不正确或过大");
            var visible = readGraph(example, true, dataset);
            visible.requireSameInputs(answer);
            visible.validateReferences();
            try {
                com.agent.training.common.workflow.plan.GradingPlan.compile(example, draft.datasetId(), Map.of(), false);
            } catch (IllegalArgumentException invalid) {
                throw new BusinessException(400, "公开题解图无法运行，请检查节点和引用");
            }
        }
        require(answer.inputs().size() <= 16 && answer.inputs().keySet().stream()
                        .allMatch(name -> FIELD_NAME.matcher(name).matches()) && answer.inputs().values().stream()
                        .allMatch(input -> INPUT_TYPES.contains(input.path("type").asText())),
                "通用判题只支持开始节点的文本与段落输入，最多 16 项，变量名须使用英文标识符");
        var end = answer.nodes().values().stream().filter(node -> Set.of("end", "answer").contains(TaskConfigGraph.type(node)))
                .findFirst().orElseThrow();
        // 单轮回答只暴露固定的 answer，复用下方断言与用例字段校验。
        JsonNode outputs = "answer".equals(TaskConfigGraph.type(end))
                ? mapper.createArrayNode().add(mapper.createObjectNode().put("variable", "answer"))
                : end.path("data").path("outputs");
        require(outputs.isArray() && !outputs.isEmpty() && outputs.size() <= 16,
                "结束节点须声明 1 至 16 个输出");
        Set<String> names = new HashSet<>();
        for (JsonNode output : outputs) {
            String name = requiredText(output.path("variable"), "结束节点输出名称", 64);
            require(FIELD_NAME.matcher(output.path("variable").textValue()).matches() && names.add(name),
                    "结束节点输出名称须使用英文标识符且不能重复");
            require(OUTPUT_TYPES.contains(output.path("value_type").asText("string")),
                    "结束节点含有不受支持的输出类型");
        }
        validateCases(draft, answer, names);
        answer.nodes().values().stream().filter(node -> "knowledge-retrieval".equals(TaskConfigGraph.type(node)))
                .forEach(node -> ((ObjectNode) node.path("data")).put("dataset_id", dataset));
        try {
            for (var test : draft.cases()) {
                var plan = com.agent.training.common.workflow.plan.GradingPlan.compile(
                        reference, draft.datasetId(), test.trajectories(), true).plan();
                plan.bind(mapper.valueToTree(test.inputs()));
                if (test.dialogue() != null) {
                    var input = test.inputs().keySet().iterator().next();
                    for (var turn : test.dialogue()) plan.bind(mapper.valueToTree(Map.of(input, turn.question())));
                }
            }
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("bad_request", invalid.getMessage());
        }
        return reference;
    }

    private TaskConfigGraph readGraph(JsonNode source, boolean answer, String dataset) {
        TaskConfigGraph.rejectSensitiveData(source, dataset);
        TaskConfigGraph graph = TaskConfigGraph.read(source, answer, new HashSet<>());
        require(graph.nodes().size() <= 10
                && graph.nodes().keySet().stream().allMatch(id -> NODE_ID.matcher(id).matches()),
                "通用判题工作流最多 10 个节点，请检查节点类型和英文节点 ID");
        for (JsonNode node : graph.nodes().values()) {
            String type = TaskConfigGraph.type(node);
            JsonNode data = node.path("data");
            // 隐藏用例不得作为外部 HTTP 参数，检索证据必须能唯一对应顶层的节点 ID。
            boolean remote = "tool".equals(type) && data.path("tool").asText().startsWith("mcp.");
            // Agent 的远程工具必须由所有用例提供模拟响应，在完整图上逐例校验。
            require(!remote && !Set.of("http-request", "document-extractor").contains(type)
                            && (!"code".equals(type) || "training.expr/1".equals(data.path("language").asText())),
                    "通用判题禁止第三方工具、HTTP、沙箱脚本和文档全文读取节点");
            require(!"knowledge-retrieval".equals(type)
                    || com.agent.training.common.workflow.plan.WorkflowCompiler.ownerOf(node) == null,
                    "通用判题的检索节点须位于容器外");
            if (answer && "llm".equals(type)) {
                require("chat".equals(data.path("model").path("mode").asText())
                                && !data.path("vision").path("enabled").asBoolean(false)
                                && !data.path("structured_output_enabled").asBoolean(false),
                        "通用判题参考图须使用普通聊天模型输出；可在提示词中要求生成 JSON 文本");
            }
            if (!"knowledge-retrieval".equals(type)) continue;
            JsonNode binding = node.path("data").path("dataset_id");
            require(dataset != null && (binding.isMissingNode() || binding.isTextual()
                            && (binding.textValue().isBlank() || dataset.equals(binding.textValue()))),
                    "知识检索节点须使用所选的同一判题共享知识库");
        }
        return graph;
    }

    private static void validateCases(GenericGradingDraft draft, TaskConfigGraph answer, Set<String> outputs) {
        for (var test : draft.cases()) {
            require(answer.inputs().keySet().containsAll(test.inputs().keySet()),
                    "隐藏用例 " + test.name() + " 包含未声明的开始变量");
            answer.inputs().forEach((name, variable) -> {
                String value = test.inputs().get(name);
                require(!variable.path("required").asBoolean() || value != null && !value.isBlank(),
                        "隐藏用例 " + test.name() + " 缺少必填输入 " + name);
                int max = variable.path("max_length").asInt(8000);
                require(max >= 0 && (value == null || max == 0 || value.codePointCount(0, value.length()) <= max),
                        "隐藏用例 " + test.name() + " 的输入超过开始节点限制：" + name);
            });
            for (var rule : test.checks()) {
                require(rule.output() == null || outputs.contains(rule.output()),
                        "隐藏用例 " + test.name() + " 的规则引用了不存在的输出");
                if (rule.retrievalNodeId() == null) continue;
                JsonNode source = answer.nodes().get(rule.retrievalNodeId());
                require(source != null && "knowledge-retrieval".equals(TaskConfigGraph.type(source)),
                        "隐藏用例 " + test.name() + " 的规则引用了不存在的知识检索节点");
            }
        }
    }
}
