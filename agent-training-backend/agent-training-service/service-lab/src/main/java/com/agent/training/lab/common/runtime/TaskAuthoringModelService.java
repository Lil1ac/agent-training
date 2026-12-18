package com.agent.training.lab.common.runtime;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.TaskAuthoringRequest;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class TaskAuthoringModelService {
    private final NodeCapabilities nodes;
    private final PlatformModelClient catalog;
    public String generate(TaskAuthoringRequest authoring) {
        validate(authoring);
        var model = catalog.resolveChat(authoring.provider(), authoring.model());
        if (model == null) throw new BusinessException("model_unavailable", "出题模型暂不可用");
        try {
            return nodes.complete(authoring.teacherId(), model, java.util.List.of(
                    new NodeCapabilities.Message("system", authoring.instructions()),
                    new NodeCapabilities.Message("user", authoring.requirement())),
                    Map.of("temperature", 0.2, "max_tokens", 4096)).text();
        } catch (WorkflowDag.NodeFailure failure) {
            if (failure.status() == WorkflowDag.Status.BUSY) {
                throw new BusinessException(429, "平台模型正忙，请稍后重试。");
            }
            throw failed();
        }
    }

    private static void validate(TaskAuthoringRequest input) {
        if (input == null || input.teacherId() == null || !nonblank(input.provider(), 255) || !nonblank(input.model(), 255)
                || !nonblank(input.instructions(), 20_000) || !nonblank(input.requirement(), 2_000)) {
            throw new BusinessException(400, "任务生成请求格式不正确。");
        }
    }

    private static boolean nonblank(String text, int limit) {
        return text != null && !text.isBlank() && text.length() <= limit;
    }

    private static BusinessException failed() {
        return new BusinessException(502, "平台模型未返回有效的教学配方。");
    }
}
