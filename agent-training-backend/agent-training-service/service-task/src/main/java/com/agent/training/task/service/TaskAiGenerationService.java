package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.model.dto.PlatformModelBinding;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@Service
public class TaskAiGenerationService {
    private static final int REQUIREMENT_LIMIT = 2_000;
    private static final Pattern JSON_FENCE = Pattern.compile("\\A```(?:json)?[\\t ]*\\R(.*)\\R```[\\t ]*\\z",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private final TaskAiPlanGenerator model;
    private final TaskAiSkillCompiler compiler;
    private final TaskConfigImportService taskConfigs;
    private final Resource prompt;
    private final Resource examplePlan;
    private final ObjectReader reader;
    private final Set<UUID> activeTeachers = ConcurrentHashMap.newKeySet();
    private final Semaphore slots = new Semaphore(2);

    public TaskAiGenerationService(TaskAiPlanGenerator model, TaskAiSkillCompiler compiler,
                                   TaskConfigImportService taskConfigs, ObjectMapper mapper,
                                   @Value("classpath:task-ai/generate.md") Resource prompt,
                                   @Value("classpath:task-ai/example-plan.json") Resource examplePlan) {
        this.model = model;
        this.compiler = compiler;
        this.taskConfigs = taskConfigs;
        this.prompt = prompt;
        this.examplePlan = examplePlan;
        this.reader = mapper.readerFor(JsonNode.class)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    public TaskConfigImportService.Preview generate(UUID teacher, UUID modelId, String requirement) {
        return withSlot(teacher, requirement, () -> {
            JsonNode plan = parsePlan(model.generatePlan(teacher, modelId, systemPrompt(), requirement.strip()));
            // 普通实训只返回预览，不创建任务。
            return previewPlan(plan);
        });
    }

    record PracticePlan(PlatformModelBinding model, JsonNode data) {}

    PracticePlan practicePlan(UUID teacher, UUID modelId, String requirement, String instructions) {
        return practicePlan(teacher, modelId, requirement, instructions, null, null);
    }

    PracticePlan practicePlan(UUID teacher, UUID modelId, String requirement, String instructions,
                                String material, PlatformModelBinding expected) {
        return practicePlan(teacher, modelId, requirement, instructions, material, expected, null);
    }

    PracticePlan practicePlan(UUID teacher, UUID modelId, String requirement, String instructions,
                               String material, PlatformModelBinding expected, String profile) {
        return withSlot(teacher, requirement, () -> {
            var binding = model.practiceModel(modelId);
            if (expected != null && !expected.equals(binding)) {
                throw new BusinessException(409, "出题模型版本已改变，保留原始草稿");
            }
            var response = model.generateOnPlatform(teacher, binding, instructions, requirement.strip(), material, profile);
            JsonNode plan;
            try {
                plan = readObject(response);
            } catch (BusinessException invalid) {
                throw new PracticeAiService.InvalidPlan(binding, "模型返回的 JSON 未通过校验，请减少单题用例或简化要求。");
            }
            if (plan.size() == 1 && plan.path("unsupported").isBoolean() && plan.path("unsupported").booleanValue()) {
                throw new BusinessException("task_ai_unsupported",
                          "当前需求超出可评测范围。请使用平台模型、共享知识库、教学工具、分支、循环、迭代或多步文本工作流。");
            }
            return new PracticePlan(binding, plan);
        });
    }

    // 两个出题入口共用教师互斥和实例容量。模型调用不占用写入草稿的数据库事务。
    private <T> T withSlot(UUID teacher, String requirement, Supplier<T> action) {
        if (requirement == null || requirement.isBlank() || requirement.length() > REQUIREMENT_LIMIT) {
            throw new BusinessException("bad_request", "请输入 1 到 2000 字的实训要求。");
        }
        if (!activeTeachers.add(teacher)) throw new BusinessException(429, "你的任务正在生成，请等待结果。");
        if (!slots.tryAcquire()) {
            activeTeachers.remove(teacher);
            throw new BusinessException(429, "AI 生成正在处理其他任务，请稍后重试。");
        }
        try {
            return action.get();
        } finally {
            slots.release();
            activeTeachers.remove(teacher);
        }
    }

    private String systemPrompt() {
        try {
            return prompt.getContentAsString(StandardCharsets.UTF_8)
                    + "\n\n下面是一份符合输出结构的完整示例。请按本次教学要求生成，不要照抄示例的内容。\n\n"
                    + examplePlan.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new BusinessException(503, "AI 生成模板暂不可用，请联系管理员。");
        }
    }

    private JsonNode readObject(String raw) {
        if (raw == null || raw.length() > 128 * 1024) throw invalidPlan();
        String content = raw.strip();
        var fence = JSON_FENCE.matcher(content);
        if (fence.matches()) content = fence.group(1);
        JsonNode plan;
        try {
            plan = reader.readTree(content);
        } catch (IOException error) {
            throw invalidPlan();
        }
        if (plan == null || !plan.isObject()) throw invalidPlan();
        return plan;
    }

    private JsonNode parsePlan(String raw) {
        JsonNode plan = readObject(raw);
        if (plan.size() == 1 && plan.path("unsupported").isBoolean()
                && plan.path("unsupported").booleanValue()) {
            throw new BusinessException("task_ai_unsupported", "目前支持普通线性工作流，可尝试模板转换或大模型提示词练习。");
        }
        if (plan.size() != 2
                || !plan.path("dsl").isObject() || !plan.path("recipe").isObject()) throw invalidPlan();
        return plan;
    }

    private TaskConfigImportService.Preview previewPlan(JsonNode plan) {
        try {
            return taskConfigs.preview(compiler.compile(plan));
        } catch (RuntimeException error) {
            // 导入校验用于人工纠正配置，错误详情可能含模型生成内容，此处只返回固定文案。
            if (error instanceof BusinessException business && business.getCode() == 503) {
                throw new BusinessException(503, "AI 任务配置编译暂不可用，请稍后重试。");
            }
            throw invalidPlan();
        }
    }

    private static BusinessException invalidPlan() {
        return new BusinessException(502, "AI 未生成可用的任务配置，请补充教学目标或简化要求后重试。");
    }
}
