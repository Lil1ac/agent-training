package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.KnowledgeQaGradingConfig;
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.agent.training.task.service.TaskConfigImportService.fields;
import static com.agent.training.task.service.TaskConfigImportService.optionalText;
import static com.agent.training.task.service.TaskConfigImportService.require;
import static com.agent.training.task.service.TaskConfigImportService.requiredText;

@Service
@RequiredArgsConstructor
public class KnowledgeQaGradingService {
    private static final Pattern CITATION = Pattern.compile("[A-Z][A-Z0-9_]*-[A-Z0-9_-]+");
    private static final List<String> NODE_TYPES = List.of("start", "knowledge-retrieval", "llm", "end");
    private static final int MAX_CASES = 6;
    private static final int MAX_QUESTION_LENGTH = 500;

    private final TaskRepositoryMapper tasks;
    private final TaskConverter converter;
    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final KnowledgeAccessClient knowledge;
    private final PlatformModelClient models;

    public record Draft(boolean enabled, UUID datasetId, UUID judgeModelId, List<KnowledgeQaGradingConfig.Case> cases) {}

    public record Prepared(Draft draft, KnowledgeQaGradingConfig pinned) {}

    public Draft getDraft(UUID taskId) {
        var result = jdbc.query("""
                SELECT knowledge_qa_grading FROM task_repository WHERE id=:id AND deleted=0
                """, Map.of("id", taskId), (row, index) -> draft(read(row.getString("knowledge_qa_grading"))));
        if (result.isEmpty()) throw new BusinessException("task_not_found", "任务不存在");
        return result.get(0);
    }

    @Transactional
    public Draft saveDraft(UUID taskId, JsonNode body) {
        Draft draft = validateDraft(body);
        var task = tasks.selectOne(new QueryWrapper<TaskRepository>().eq("id", taskId).last("FOR UPDATE"));
        if (task == null) throw new BusinessException("task_not_found", "任务不存在");
        if (draft.enabled()) validateTask(converter.toDTO(task), draft);
        jdbc.update("""
                UPDATE task_repository SET knowledge_qa_grading=CAST(:config AS jsonb), updated_at=CURRENT_TIMESTAMP
                WHERE id=:id AND deleted=0
                """, Map.of("id", taskId, "config", serialize(draft)));
        return draft;
    }

    public KnowledgeQaGradingConfig getVersion(UUID taskId, UUID versionId) {
        var result = jdbc.query("""
                SELECT knowledge_qa_grading FROM task_publication WHERE task_id=:taskId AND id=:id
                """, Map.of("taskId", taskId, "id", versionId),
                (row, index) -> read(row.getString("knowledge_qa_grading")));
        if (result.isEmpty()) throw new BusinessException("task_version_not_found", "任务发布版本不存在");
        return result.get(0);
    }

    public Prepared preparePublication(UUID taskId) {
        Draft draft = getDraft(taskId);
        if (!draft.enabled()) return new Prepared(draft, KnowledgeQaGradingConfig.disabled());
        // 远程校验放在锁定任务行前。发布事务会再次确认教师配置没有发生竞争变更。
        String revision = knowledge.getGradingCorpusRevision(draft.datasetId());
        require(revision != null && !revision.isBlank(), "所选判题资料尚未就绪");
        var judge = models.resolveLlm(draft.judgeModelId());
        require(judge != null && judge.revision() != null && draft.judgeModelId().equals(judge.id())
                        && judge.provider() != null && !judge.provider().isBlank() && judge.model() != null
                        && !judge.model().isBlank(),
                "请选择资源目录中可用的聊天模型作为判题模型");
        return new Prepared(draft, new KnowledgeQaGradingConfig(true, draft.datasetId(), draft.judgeModelId(),
                draft.cases(), revision, judge.provider(), judge.model(), judge.revision()));
    }

    KnowledgeQaGradingConfig forPublication(TaskDTO task, Draft draft, Prepared prepared) {
        if (!draft.enabled()) return KnowledgeQaGradingConfig.disabled();
        if (prepared == null || !draft.equals(prepared.draft())) {
            throw new BusinessException(409, "判题草稿已变更，请重新发布以确认资料和模型版本");
        }
        JsonNode reference = validateTask(task, draft);
        task.setReferenceGraph(mapper.convertValue(reference, new TypeReference<>() {}));
        return prepared.pinned();
    }

    String serialize(Object config) {
        try {
            return mapper.writeValueAsString(config);
        } catch (JsonProcessingException error) {
            throw new BusinessException("bad_task_json", "知识问答判题配置序列化失败");
        }
    }

    private KnowledgeQaGradingConfig read(String json) {
        if (json == null) return KnowledgeQaGradingConfig.disabled();
        try {
            return mapper.readValue(json, KnowledgeQaGradingConfig.class);
        } catch (JsonProcessingException error) {
            throw new BusinessException("bad_task_snapshot", "知识问答判题配置无法读取");
        }
    }

    private static Draft draft(KnowledgeQaGradingConfig config) {
        return new Draft(config.enabled(), config.datasetId(), config.judgeModelId(), config.cases());
    }

    static Draft validateDraft(JsonNode body) {
        fields(body, Set.of("enabled", "datasetId", "judgeModelId", "cases"), "知识问答判题配置");
        require(body.path("enabled").isBoolean(), "判题开关须为布尔值");
        boolean enabled = body.path("enabled").booleanValue();
        UUID datasetId = readId(body.path("datasetId"), "判题共享知识库", enabled);
        UUID judgeModelId = readId(body.path("judgeModelId"), "判题模型", enabled);
        JsonNode cases = body.path("cases");
        require(cases.isArray() && cases.size() <= MAX_CASES && (!enabled || !cases.isEmpty()),
                "最多配置 6 个用例，启用时至少需要 1 个");
        var validated = new ArrayList<KnowledgeQaGradingConfig.Case>(cases.size());
        Set<String> names = new HashSet<>();
        for (JsonNode item : cases) {
            String label = "第 " + (validated.size() + 1) + " 个隐藏用例";
            fields(item, Set.of("name", "question", "expectedFacts", "referenceText", "citation"), label);
            String name = requiredText(item.path("name"), label + "名称", 80);
            require(names.add(name), "隐藏用例名称不可重复");
            String citation = optionalNullableText(item.path("citation"), label + "条款编号", 34);
            if (citation.startsWith("[") && citation.endsWith("]")) {
                citation = citation.substring(1, citation.length() - 1);
            }
            require(citation.isEmpty() || citation.length() <= 32 && CITATION.matcher(citation).matches(),
                    label + "条款编号应形如 L-01");
            String reference = optionalNullableText(item.path("referenceText"), label + "资料原文", 2000);
            require(citation.isEmpty() || !reference.isBlank(), label + "有引用时须填写可检索到的资料原文");
            validated.add(new KnowledgeQaGradingConfig.Case(name,
                    requiredText(item.path("question"), label + "问题", MAX_QUESTION_LENGTH),
                    requiredText(item.path("expectedFacts"), label + "评分要点", 1000), reference,
                    citation.isEmpty() ? null : citation));
        }
        return new Draft(enabled, datasetId, judgeModelId, List.copyOf(validated));
    }

    private static UUID readId(JsonNode node, String label, boolean required) {
        String value = optionalNullableText(node, label, 36);
        if (value.isEmpty() && !required) return null;
        try {
            UUID id = UUID.fromString(value);
            require(id.toString().equalsIgnoreCase(value), label + "编号无效");
            return id;
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("bad_task_config", "请选择有效的" + label);
        }
    }

    private static String optionalNullableText(JsonNode node, String label, int limit) {
        return node.isNull() ? "" : optionalText(node, label, limit, "");
    }

    private JsonNode validateTask(TaskDTO draft, Draft grading) {
        require("workflow".equals(draft.getWorkflowMode()), "知识问答判题仅用于普通工作流");
        JsonNode protocol = mapper.valueToTree(draft.getStandardStepProtocol());
        require("STANDARD".equals(protocol.path("mode").asText()) && protocol.path("steps").isArray()
                && !protocol.path("steps").isEmpty(), "知识问答判题需要配置标准演练步骤");
        String dataset = grading.datasetId().toString();
        JsonNode reference = mapper.valueToTree(draft.getReferenceGraph());
        TaskConfigGraph answer = readGraph(reference, true, dataset);
        TaskConfigGraph template = readGraph(mapper.valueToTree(draft.getTemplateGraph()), false, dataset);
        template.requireSubgraphOf(answer);
        answer.validateReferences();
        template.validateReferences();
        // 导入包可不含资源 ID，只在校验副本和发布快照中绑定教师选择的共享知识库。
        for (var node : answer.nodes().values()) {
            if ("knowledge-retrieval".equals(TaskConfigGraph.type(node))) {
                ((ObjectNode) node.path("data")).put("dataset_id", dataset);
            }
        }
        for (JsonNode node : template.nodes().values()) {
            if (!"knowledge-retrieval".equals(TaskConfigGraph.type(node))) continue;
            require(matchesDataset(node.path("data").path("dataset_id"), dataset),
                    "学生模板中的检索节点只能预设同一判题共享知识库");
        }
        try {
            var plan = com.agent.training.common.workflow.plan.GradingPlan.compile(reference, grading.datasetId());
            plan.knowledgeQuestion();
            for (var test : grading.cases()) {
                plan.plan().bind(mapper.createObjectNode().put("question", test.question()));
            }
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("bad_request", invalid.getMessage());
        }
        return reference;
    }

    private static boolean matchesDataset(JsonNode value, String dataset) {
        return value.isMissingNode() || value.isTextual()
                && (value.textValue().isBlank() || dataset.equals(value.textValue()));
    }

    private TaskConfigGraph readGraph(JsonNode source, boolean answer, String dataset) {
        TaskConfigGraph.rejectSensitiveData(source, dataset);
        TaskConfigGraph graph = TaskConfigGraph.read(source, answer, new HashSet<>());
        require(graph.nodes().size() <= NODE_TYPES.size()
                        && graph.nodes().values().stream().allMatch(node -> NODE_TYPES.contains(TaskConfigGraph.type(node))),
                "知识问答判题图只支持开始、知识检索、大模型和结束节点");
        return graph;
    }
}
