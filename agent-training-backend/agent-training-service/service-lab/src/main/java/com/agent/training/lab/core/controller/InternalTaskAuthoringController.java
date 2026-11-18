package com.agent.training.lab.core.controller;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.lab.common.runtime.TaskAuthoringModelService;
import com.agent.training.task.client.TaskAuthoringClient;
import com.agent.training.task.dto.TaskAuthoringRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/task-authoring")
@RequiredArgsConstructor
public class InternalTaskAuthoringController implements TaskAuthoringClient {
    private final TaskAuthoringModelService model;

    @Override
    @PostMapping("/generate")
    public TaskAuthoringRequest.Result generate(@RequestBody TaskAuthoringRequest request) {
        if (!"agent-service-task".equals(RequestIdentity.current().serviceName())) {
            throw new BusinessException(403, "仅任务服务可以生成实训任务。");
        }
        return new TaskAuthoringRequest.Result(model.generate(request));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ApiResponse<Void> invalidJson() {
        // 解析错误可能包含教学需求片段，响应和日志不返回正文。
        return ApiResponse.businessError(400, "bad_request", "任务生成请求格式不正确。");
    }
}
