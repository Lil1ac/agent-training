package com.agent.training.lab.standard.service;

import com.agent.training.lab.standard.dto.*;
import org.springframework.core.io.Resource;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.UUID;

public interface StandardTrainingService {
    StandardTrainingViewDTO getView(UUID userId, UUID taskId);

    StudentStandardStateDTO saveGraph(SaveStandardGraphRequest request);

    StepValidationResultDTO validateCurrentStep(StepActionRequest request);

    StudentStandardStateDTO completeCurrentStep(StepActionRequest request);

    Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, Object inputs);

    /**
     * 停止正在运行的流式任务（调用 Dify POST /workflows/tasks/:task_id/stop）。
     */
    void stopRun(UUID userId, UUID taskId, String difyTaskId);

    /**
     * 上传文件到 Dify，返回 upload_file_id 供 run 时 inputs 引用。
     */
    String uploadFile(UUID taskId, UUID userId, Resource fileResource);

    /**
     * 获取 Dify 应用信息（info + site），用于标准演练页或任务详情展示 name、description、custom_disclaimer 等。
     */
    AppInfoViewDTO getAppInfo(UUID taskId);

    void resetState(UUID userId, UUID taskId);
}

