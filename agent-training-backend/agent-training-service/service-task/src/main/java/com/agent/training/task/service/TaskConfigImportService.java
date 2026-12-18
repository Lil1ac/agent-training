package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.common.workflow.plan.WorkflowCompiler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TaskConfigImportService {
    private static final Set<String> FIELDS = Set.of("schemaVersion", "name", "mode", "description", "difficulty",
            "tags", "taskType", "templateGraph", "answerGraph", "standardStepProtocol", "testCases");
    private static final Set<String> DIFFICULTIES = Set.of("简单", "中等", "困难");
    private static final Set<String> TASK_TYPES = Set.of("流程编排", "智能对话", "知识问答", "插件工具", "基础功能");

    private final ObjectMapper mapper;
    private final TaskConverter converter;
    private final TaskService tasks;

    public Preview preview(JsonNode packageData) {
        require(packageData != null && packageData.isObject(), "任务配置必须是 JSON 对象");
        fields(packageData, FIELDS, "任务配置");
        require(packageData.path("schemaVersion").isIntegralNumber()
                && packageData.path("schemaVersion").asInt(-1) == 1
                && packageData.path("schemaVersion").canConvertToInt(), "任务配置版本须为 1");
        boolean chat = "chat".equals(packageData.path("mode").textValue());
        require(chat || "workflow".equals(packageData.path("mode").textValue()), "任务配置的工作流模式无效");
        TaskConfigGraph.rejectSensitiveData(packageData);

        ObjectNode draft = packageData.deepCopy();
        draft.put("name", requiredText(draft.path("name"), "任务名称", 255));
        draft.put("description", optionalText(draft.path("description"), "任务说明", 30_000, ""));
        draft.put("difficulty", option(draft, "difficulty", "难度", "中等", DIFFICULTIES));
        draft.put("taskType", option(draft, "taskType", "任务类型", "流程编排", TASK_TYPES));
        normalizeTags(draft);

        Set<String> warnings = new LinkedHashSet<>();
        var answerCopy = draft.path("answerGraph");
        var templateCopy = draft.path("templateGraph");
        if (chat) {
            try {
                answerCopy = WorkflowCompiler.chatGraph(answerCopy);
                templateCopy = WorkflowCompiler.chatGraph(templateCopy);
            } catch (IllegalArgumentException invalid) {
                throw new com.agent.training.common.exception.BusinessException("bad_request", invalid.getMessage());
            }
        }
        TaskConfigGraph answer = TaskConfigGraph.read(answerCopy, true, warnings);
        TaskConfigGraph template = TaskConfigGraph.read(templateCopy, false, warnings);
        template.requireSubgraphOf(answer);
        answer.validateReferences();
        template.validateReferences();
        if (draft.path("standardStepProtocol").isMissingNode()) {
            draft.putObject("standardStepProtocol").put("mode", "STANDARD").put("version", "v1").putArray("steps");
        }
        TaskConfigProtocol.validate(draft.path("standardStepProtocol"), template, answer, warnings);
        if (draft.path("testCases").isMissingNode()) draft.putArray("testCases");
        normalizeTestCases(draft.path("testCases"), answer);
        // 任务包不能携带环境绑定。占位只存在于编译副本，发布和运行仍要求选择授权的真实知识库。
        JsonNode copy = draft.path("answerGraph").deepCopy();
        for (var node : copy.path("graph").path("nodes")) {
            if ("knowledge-retrieval".equals(TaskConfigGraph.type(node))) {
                ((ObjectNode) node.path("data")).put("dataset_id", new UUID(0L, 0L).toString());
                warnings.add("请在发布前为知识检索节点选择可用的共享知识库。");
            } else if ("document-extractor".equals(TaskConfigGraph.type(node))) {
                // 便携包不携带来源环境的资料 ID。真实执行仍要按运行人和当前索引版本检查。
                String placeholder = new UUID(0L, 0L).toString();
                ((ObjectNode) node.path("data")).put("dataset_id", placeholder).put("document_id", placeholder);
                warnings.add("运行前请选择当前环境中有权限的知识库和文档。");
            }
        }
        try {
            var plan = chat ? WorkflowCompiler.compileChat(copy) : WorkflowCompiler.compile(copy);
            for (var test : draft.path("testCases")) plan.bind(test.path("question"));
        } catch (IllegalArgumentException invalid) {
            throw new com.agent.training.common.exception.BusinessException("bad_request", invalid.getMessage());
        }
        return new Preview(draft, List.copyOf(warnings));
    }

    public TaskRepository create(JsonNode packageData, UUID teacherId) {
        // 创建与预览共用校验，整份配置仅在通过后执行一次写入。
        ObjectNode draft = preview(packageData).draft().deepCopy();
        draft.remove("schemaVersion");
        draft.set("workflowMode", draft.remove("mode"));
        draft.set("referenceGraph", draft.remove("answerGraph"));
        TaskDTO dto = mapper.convertValue(draft, TaskDTO.class);
        TaskRepository task = converter.toEntity(dto);
        task.setRuntimeMonitorTeacherId(teacherId);
        return tasks.createTask(task);
    }

    private void normalizeTags(ObjectNode draft) {
        JsonNode raw = draft.path("tags");
        Set<String> tags = new LinkedHashSet<>();
        if (!raw.isMissingNode()) {
            require(raw.isArray() && raw.size() <= 20, "任务标签须为数组，最多 20 项");
            for (JsonNode entry : raw) {
                String tag = requiredText(entry, "任务标签", 50);
                require(!tag.contains(","), "任务标签不能包含英文逗号");
                tags.add(tag);
            }
        }
        require(String.join(",", tags).length() <= 255, "任务标签总长度不能超过 255 字符");
        var normalized = draft.putArray("tags");
        tags.forEach(normalized::add);
    }

    private static void normalizeTestCases(JsonNode cases, TaskConfigGraph answer) {
        require(cases.isArray() && cases.size() <= 50, "建议测试须为数组，最多 50 组");
        for (JsonNode test : cases) {
            fields(test, Set.of("question", "hint"), "建议测试");
            JsonNode question = test.path("question");
            require(question.isObject(), "建议测试的 question 须为输入变量对象");
            question.fields().forEachRemaining(input -> {
                require(answer.inputs().containsKey(input.getKey()), "建议测试引用了不存在的开始输入 " + input.getKey());
                require(input.getValue().isValueNode() && !input.getValue().isNull(),
                        "建议测试输入 " + input.getKey() + " 须为字符串、数值或布尔值");
                // 教师表单把建议输入当作字符串编辑，统一为表单可往返保存的格式。
                input.setValue(com.fasterxml.jackson.databind.node.TextNode.valueOf(input.getValue().asText()));
            });
            answer.inputs().forEach((name, variable) -> {
                JsonNode value = question.path(name);
                if (variable.path("required").asBoolean(false)) {
                    require(!value.isMissingNode() && !value.asText().isBlank(), "建议测试缺少必填输入 " + name);
                }
            });
            optionalText(test.path("hint"), "预期输出", 10_000, "");
        }
    }

    private static String option(ObjectNode draft, String key, String label, String fallback, Set<String> options) {
        String value = optionalText(draft.path(key), label, 50, fallback);
        require(options.contains(value), label + "不在平台可选项内");
        return value;
    }

    static void fields(JsonNode node, Set<String> accepted, String label) {
        require(node.isObject(), label + "须为对象");
        node.fieldNames().forEachRemaining(key -> require(accepted.contains(key), label + "含有未支持的字段 " + key));
    }

    static String requiredText(JsonNode node, String label, int limit) {
        String value = optionalText(node, label, limit, "");
        require(!value.isBlank(), label + "不能为空");
        return value;
    }

    static String optionalText(JsonNode node, String label, int limit, String fallback) {
        if (node.isMissingNode()) return fallback;
        require(node.isTextual() && node.textValue().length() <= limit, label + "须为不超过 " + limit + " 字符的文本");
        return node.textValue().strip();
    }

    static void require(boolean valid, String message) {
        if (!valid) throw new BusinessException("bad_task_config", message);
    }

    public record Preview(ObjectNode draft, List<String> warnings) {}
}
