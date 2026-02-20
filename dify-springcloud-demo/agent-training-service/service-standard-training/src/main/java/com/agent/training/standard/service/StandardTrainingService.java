package com.agent.training.standard.service;

import com.agent.training.standard.dto.*;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.UUID;

public interface StandardTrainingService {
    StandardTrainingViewDTO getView(UUID userId, UUID taskId);

    StudentStandardStateDTO saveGraph(SaveStandardGraphRequest request);

    StepValidationResultDTO validateCurrentStep(StepActionRequest request);

    StudentStandardStateDTO completeCurrentStep(StepActionRequest request);

    Flux<ServerSentEvent<String>> runStream(UUID userId, UUID taskId, Object inputs);

    void resetState(UUID userId, UUID taskId);
}

