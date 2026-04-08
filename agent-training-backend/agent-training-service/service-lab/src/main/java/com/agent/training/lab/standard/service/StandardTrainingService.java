package com.agent.training.lab.standard.service;

import com.agent.training.lab.standard.dto.*;
import org.springframework.core.io.Resource;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface StandardTrainingService {
    StandardTrainingViewDTO getView(UUID userId, UUID taskId);

    /**
     * 批量获取标准演练视图（仅进度状态），用于解决前端 N+1 查询问题。
     */
    Map<UUID, StandardViewBatchItemDTO> getViewBatch(UUID userId, List<UUID> taskIds);

    StudentStandardStateDTO saveGraph(SaveStandardGraphRequest request);

    StepValidationResultDTO validateCurrentStep(StepActionRequest request);

    StudentStandardStateDTO completeCurrentStep(StepActionRequest request);

    Flux<ServerSentEvent<String>> runStream(RunStandardRequest request);

    void stopRun(UUID userId, UUID taskId, String difyTaskId);

    String uploadFile(UUID taskId, UUID userId, Resource fileResource);

    AppInfoViewDTO getAppInfo(UUID taskId);

    void resetState(UUID userId, UUID taskId);

    void submitTask(UUID userId, UUID taskId);

    StandardRunPreflightDTO runPreflight(UUID userId);
}
