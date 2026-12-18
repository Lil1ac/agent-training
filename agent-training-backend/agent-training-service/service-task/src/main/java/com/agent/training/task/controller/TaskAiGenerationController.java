package com.agent.training.task.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.task.service.PracticeAiService;
import com.agent.training.task.service.TaskAiGenerationService;
import com.agent.training.task.service.TaskConfigImportService;
import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RequireTeacher
@RestController
@RequestMapping("/api/task/manage")
@RequiredArgsConstructor
public class TaskAiGenerationController {
    private final TaskAiGenerationService generation;
    private final PracticeAiService practice;

    @PostMapping("/config/generate")
    @Operation(summary = "根据实训要求生成任务草稿预览")
    public TaskConfigImportService.Preview generate(@RequestBody JsonNode request) {
        String requirement = requirement(request);
        return generation.generate(RequestIdentity.current().self(null), modelId(request.get("modelId")), requirement);
    }

    @PostMapping("/practice/generate")
    @Audited(action = "generate_practice", summary = "AI 创建题库草稿")
    @Operation(summary = "生成未发布的题目、起始图、参考图和判题用例")
    public UUID generatePractice(@RequestBody JsonNode request) {
        String requirement = requirement(request);
        return practice.create(RequestIdentity.current().self(null), modelId(request.get("modelId")), requirement);
    }

    private static String requirement(JsonNode request) {
        if (request == null || !request.isObject() || !request.path("requirement").isTextual()
                || request.size() != (request.has("modelId") ? 2 : 1)) {
            throw new BusinessException("bad_request", "实训要求须为文本。");
        }
        return request.path("requirement").textValue();
    }

    private static UUID modelId(JsonNode value) {
        if (value == null) return null;
        if (value.isTextual() && value.textValue().length() == 36) {
            try {
                return UUID.fromString(value.textValue());
            } catch (IllegalArgumentException ignored) {
                // 与其他格式错误使用相同的文案，不返回输入内容。
            }
        }
        throw new BusinessException("bad_request", "请选择平台目录中的生成模型。");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ApiResponse<Void> invalidJson() {
        // 默认异常处理会记录解析异常；这里避免把教师输入片段写入日志或错误响应。
        return ApiResponse.businessError(400, "bad_request", "请提交有效的实训要求。");
    }
}
