package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.MeetingNotesGradingConfig;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.mapper.TaskRepositoryMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static com.agent.training.task.service.TaskConfigImportService.fields;
import static com.agent.training.task.service.TaskConfigImportService.require;
import static com.agent.training.task.service.TaskConfigImportService.requiredText;

/** 独立读写题库，避免公开任务 DTO 和建议测试意外携带隐藏输入。 */
@Service
@RequiredArgsConstructor
public class MeetingNotesGradingService {
    private static final Set<String> INPUTS = Set.of("topic", "decisions", "actions");
    private static final Set<String> INPUT_TYPES = Set.of("text-input", "paragraph");
    private static final Set<String> NODE_TYPES = Set.of("start", "template-transform", "end");
    private static final int MAX_CASES = 6;

    private final TaskRepositoryMapper tasks;
    private final TaskConverter converter;
    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public MeetingNotesGradingConfig getDraft(UUID taskId) {
        var result = jdbc.query("""
                SELECT meeting_notes_grading FROM task_repository WHERE id=:id AND deleted=0
                """, Map.of("id", taskId), (row, index) -> read(row.getString("meeting_notes_grading")));
        if (result.isEmpty()) throw new BusinessException("task_not_found", "任务不存在");
        return result.get(0);
    }

    @Transactional
    public MeetingNotesGradingConfig saveDraft(UUID taskId, JsonNode body) {
        MeetingNotesGradingConfig config = validateConfig(body);
        // 与发布竞争同一行锁，启用校验与配置写入基于同一份草稿。
        var task = tasks.selectOne(new QueryWrapper<TaskRepository>().eq("id", taskId).last("FOR UPDATE"));
        if (task == null) throw new BusinessException("task_not_found", "任务不存在");
        if (config.enabled()) validateTask(converter.toDTO(task));
        jdbc.update("""
                UPDATE task_repository SET meeting_notes_grading=CAST(:config AS jsonb), updated_at=CURRENT_TIMESTAMP
                WHERE id=:id AND deleted=0
                """, Map.of("id", taskId, "config", serialize(config)));
        return config;
    }

    public MeetingNotesGradingConfig getVersion(UUID taskId, UUID versionId) {
        var result = jdbc.query("""
                SELECT meeting_notes_grading FROM task_publication WHERE task_id=:taskId AND id=:id
                """, Map.of("taskId", taskId, "id", versionId), (row, index) -> read(row.getString("meeting_notes_grading")));
        if (result.isEmpty()) throw new BusinessException("task_version_not_found", "任务发布版本不存在");
        return result.get(0);
    }

    MeetingNotesGradingConfig forPublication(TaskDTO draft, MeetingNotesGradingConfig config) {
        if (!config.enabled()) return MeetingNotesGradingConfig.disabled();
        validateTask(draft);
        return config;
    }

    String serialize(MeetingNotesGradingConfig config) {
        try {
            return mapper.writeValueAsString(config);
        } catch (JsonProcessingException error) {
            throw new BusinessException("bad_task_json", "会议纪要判题配置序列化失败");
        }
    }

    private MeetingNotesGradingConfig read(String json) {
        if (json == null) return MeetingNotesGradingConfig.disabled();
        try {
            return mapper.readValue(json, MeetingNotesGradingConfig.class);
        } catch (JsonProcessingException error) {
            throw new BusinessException("bad_task_snapshot", "会议纪要判题配置无法读取");
        }
    }

    static MeetingNotesGradingConfig validateConfig(JsonNode body) {
        fields(body, Set.of("enabled", "cases"), "判题配置");
        require(body.path("enabled").isBoolean(), "判题开关须为布尔值");
        boolean enabled = body.path("enabled").booleanValue();
        JsonNode cases = body.path("cases");
        require(cases.isArray() && cases.size() <= MAX_CASES && (!enabled || !cases.isEmpty()),
                "最多配置 6 个隐藏用例，启用时至少配置 1 个");
        var validated = new ArrayList<MeetingNotesGradingConfig.Case>(cases.size());
        Set<String> names = new HashSet<>();
        for (JsonNode item : cases) {
            String label = "第 " + (validated.size() + 1) + " 个隐藏用例";
            fields(item, Set.of("name", "topic", "decisions", "actions"), label);
            String name = requiredText(item.path("name"), label + "名称", 80);
            require(names.add(name), "隐藏用例名称不可重复");
            validated.add(new MeetingNotesGradingConfig.Case(
                    name,
                    requiredText(item.path("topic"), label + "的会议主题", 120),
                    requiredText(item.path("decisions"), label + "的会议决定", 2000),
                    requiredText(item.path("actions"), label + "的后续待办", 2000)));
        }
        return new MeetingNotesGradingConfig(enabled, List.copyOf(validated));
    }

    private void validateTask(TaskDTO draft) {
        require("workflow".equals(draft.getWorkflowMode()), "会议纪要判题仅用于普通工作流");
        JsonNode protocol = mapper.valueToTree(draft.getStandardStepProtocol());
        require("STANDARD".equals(protocol.path("mode").asText()) && protocol.path("steps").isArray()
                && !protocol.path("steps").isEmpty(), "会议纪要判题需要配置标准演练步骤");
        validateGraph(draft.getTemplateGraph(), false);
        TaskConfigGraph reference = validateGraph(draft.getReferenceGraph(), true);
        try {
            com.agent.training.common.workflow.plan.WorkflowCompiler.compile(mapper.valueToTree(draft.getReferenceGraph()));
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("bad_request", invalid.getMessage());
        }
        require(reference.nodes().size() == NODE_TYPES.size(), "参考工作流须依次连接开始、模板转换和结束节点");
        JsonNode transform = findNode(reference, "template-transform");
        String transformId = transform.path("id").asText();
        JsonNode bindings = transform.path("data").path("variables");
        require(bindings.isArray() && bindings.size() == INPUTS.size(), "参考工作流须映射三项会议输入");
        Set<String> bound = new HashSet<>();
        for (JsonNode binding : bindings) {
            String name = binding.path("variable").asText();
            require(INPUTS.contains(name) && bound.add(name)
                            && selector(binding.path("value_selector"), reference.start(), name),
                    "参考工作流须将会议输入映射至模板转换节点的同名变量");
        }
        JsonNode outputs = findNode(reference, "end").path("data").path("outputs");
        require(outputs.isArray() && outputs.size() == 1
                        && "minutes".equals(outputs.path(0).path("variable").asText())
                        && "string".equals(outputs.path(0).path("value_type").asText())
                        && selector(outputs.path(0).path("value_selector"), transformId, "output"),
                "参考工作流须将模板转换的输出配置为字符串 minutes");
    }

    private TaskConfigGraph validateGraph(Map<String, Object> data, boolean answer) {
        var config = TaskConfigGraph.read(mapper.valueToTree(data), answer, new HashSet<>());
        require(config.nodes().size() <= NODE_TYPES.size()
                        && config.nodes().values().stream().allMatch(node -> NODE_TYPES.contains(TaskConfigGraph.type(node))),
                config.label() + "仅支持开始、模板转换和结束节点");
        require(config.inputs().keySet().equals(INPUTS) && config.inputs().values().stream()
                        .allMatch(variable -> INPUT_TYPES.contains(variable.path("type").asText())),
                config.label() + "须声明 topic、decisions、actions 三项文本输入");
        return config;
    }

    private static JsonNode findNode(TaskConfigGraph graph, String type) {
        return graph.nodes().values().stream().filter(node -> type.equals(TaskConfigGraph.type(node)))
                .findFirst().orElseThrow(() -> new BusinessException("bad_task_config", "参考工作流缺少" + type + "节点"));
    }

    private static boolean selector(JsonNode value, String nodeId, String variable) {
        return value.isArray() && value.size() == 2
                && nodeId.equals(value.path(0).textValue()) && variable.equals(value.path(1).textValue());
    }
}
