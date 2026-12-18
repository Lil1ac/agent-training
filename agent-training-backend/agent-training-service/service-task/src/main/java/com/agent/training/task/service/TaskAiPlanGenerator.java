package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.client.TaskAuthoringClient;
import com.agent.training.task.dto.TaskAuthoringRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TaskAiPlanGenerator {
    private final PlatformModelClient models;
    private final TaskAuthoringClient runtime;
    private final TaskAiModelClient externalModel;

    public String generatePlan(UUID teacher, UUID modelId, String instructions, String requirement) {
        PlatformModelBinding model = selectModel(modelId);
        if (model == null) {
            if (modelId != null) throw new BusinessException(400, "所选生成模型已不可用，请重新选择。");
            if (externalModel.configured()) return externalModel.generatePlan(instructions, requirement);
            throw new BusinessException(503, "请选择一个可用的生成模型，或请管理员设置平台默认大模型。");
        }

        return generateOnPlatform(teacher, model, instructions, requirement);
    }

    PlatformModelBinding practiceModel(UUID modelId) {
        // 同一平台模型还要用于参考图和语义评审，独立出题接口的地址和凭据不能写入题库。
        var model = selectModel(modelId);
        if (model == null || model.id() == null || !"llm".equals(model.type())
                || modelId != null && !modelId.equals(model.id())) {
            throw new BusinessException(modelId == null ? 503 : 400, "请为 AI 出题选择可用的平台对话模型。");
        }
        return model;
    }

    String generateOnPlatform(UUID teacher, PlatformModelBinding model, String instructions, String requirement) {
        return generateOnPlatform(teacher, model, instructions, requirement, null);
    }

    String generateOnPlatform(UUID teacher, PlatformModelBinding model, String instructions, String requirement, String material) {
        return generateOnPlatform(teacher, model, instructions, requirement, material, null);
    }

    String generateOnPlatform(UUID teacher, PlatformModelBinding model, String instructions, String requirement,
                              String material, String profile) {
        // 选定平台模型后只调用一次。运行失败时不把教师需求再次发送给其他模型服务。
        TaskAuthoringRequest.Result result;
        try {
            result = runtime.generate(new TaskAuthoringRequest(teacher, model.provider(), model.model(), instructions,
                    requirement, material, profile));
        } catch (BusinessException error) {
            throw inferenceFailure(error);
        } catch (feign.codec.DecodeException decoded) {
            // Lab 的 HTTP 200 业务错误会被 Feign 再包一层。保留未确认状态，不转发响应原文。
            throw decoded.getCause() instanceof BusinessException error ? inferenceFailure(error) : modelFailure();
        } catch (feign.RetryableException transport) {
            // 连接中断时模型可能已经执行。留给教师核实，不能用自动修正重放。
            throw new BusinessException(504, "未确认出题模型的响应");
        } catch (RuntimeException error) {
            throw modelFailure();
        }
        if (result == null || result.text() == null || result.text().isBlank()) throw modelFailure();
        return result.text();
    }

    private PlatformModelBinding selectModel(UUID modelId) {
        try {
            return modelId == null ? models.defaultLlm() : models.resolveLlm(modelId);
        } catch (RuntimeException error) {
            if (modelId == null && externalModel.configured()) return null;
            throw new BusinessException(503, "平台模型目录暂不可用，请稍后重试或联系管理员。");
        }
    }

    private static BusinessException modelFailure() {
        return new BusinessException(502, "平台模型未能完成任务生成，请检查模型配置后重试。");
    }

    private static BusinessException inferenceFailure(BusinessException error) {
        return switch (error.getCode()) {
            case 429 -> new BusinessException(429, "平台模型正忙，请稍后重试。");
            case 504 -> new BusinessException(504, "未能确认出题模型的响应");
            default -> modelFailure();
        };
    }
}
