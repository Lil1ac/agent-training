package com.agent.training.lab.core.service.impl;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.lab.common.console.LabWorkflowExecutionService;
import com.agent.training.lab.common.progress.StudentTaskProgressConverter;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.runtime.WorkflowRunAdmissionService;
import com.agent.training.lab.common.runtime.WorkflowRunKey;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.lab.core.dto.LabRunRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.test.StepVerifier;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LabWorkflowServiceImplTest {

    @Mock
    private StudentTaskProgressService progressService;
    @Mock
    private StandardStepValidator stepValidator;
    @Mock
    private TaskClient taskClient;
    private final StudentWorkflowEngine student = mock(StudentWorkflowEngine.class);
    @Mock
    private WorkflowRunStore runStore;
    @Mock
    private LabWorkflowExecutionService labWorkflowExecutionService;
    @Mock
    private ExecutionClient executionClient;
    @Mock
    private KnowledgeAccessClient knowledgeAccessClient;

    private LabWorkflowServiceImpl service;
    private UUID userId;
    private UUID taskId;
    private TaskDTO task;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        service = new LabWorkflowServiceImpl(
                progressService,
                stepValidator,
                taskClient,
                new WorkflowResourceAuthorization(knowledgeAccessClient),
                new WorkflowRunAdmissionService(runStore, progressService, stepValidator, objectMapper, mock(com.agent.training.lab.common.runtime.WorkflowRunQueueStore.class)),
                labWorkflowExecutionService,
                executionClient,
                objectMapper,
                new StudentTaskProgressConverter(),
                student
        );
        userId = UUID.randomUUID();
        taskId = UUID.randomUUID();
        task = new TaskDTO();
        task.setId(taskId);
        task.setWorkflowMode("workflow");
        lenient().when(taskClient.getTaskById(taskId)).thenReturn(task);
    }

    @Test
    void preflightReturnsTheEngineRunState() {
        when(labWorkflowExecutionService.isRunning(userId)).thenReturn(true);

        assertThat(service.runPreflight(userId).isRunning()).isTrue();
    }

    @Test
    void standardRunChecksStepsBeforeCallingTheEngine() {
        StudentTaskProgress progress = new StudentTaskProgress();
        task.setPublishedVersionId(UUID.randomUUID());
        progress.setTaskVersionId(task.getPublishedVersionId());
        when(student.prepareAdmission(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenReturn(new StudentWorkflowEngine.Prepared(null, null,
                        new StudentWorkflowEngine.Bindings(Map.of(), Map.of()), java.util.List.of(), Workload.INTERACTIVE));
        when(progressService.getForUpdate(userId, taskId, "standard")).thenReturn(progress);

        // 统一入口先校验图非空，再进入标准步骤校验；用最小图抵达原测试边界。
        LabRunRequest request = new LabRunRequest();
        request.setGraph(Map.of("nodes", java.util.List.of()));
        StepVerifier.create(service.runStream(userId, taskId, request, "standard",
                        new WorkflowRunKey(UUID.randomUUID(), "fingerprint")))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(BusinessException.class);
                    assertThat(((BusinessException) error).getErrorCode()).isEqualTo("steps_not_completed");
                })
                .verify();

        verifyNoInteractions(labWorkflowExecutionService);
    }

    @Test
    void unauthorizedKnowledgeNeverReachesRunAdmissionOrEngineInEitherExecutionMode() {
        doThrow(new BusinessException(403, "无权访问指定的知识库")).when(knowledgeAccessClient).authorize(any());
        Map<String, Object> graph = Map.of("dataset_id", UUID.randomUUID().toString());
        var request = new LabRunRequest();
        request.setGraph(graph);
        var key = new WorkflowRunKey(UUID.randomUUID(), "fingerprint");

        StepVerifier.create(service.runStream(userId, taskId, request, "experiment", key))
                .expectErrorSatisfies(error -> assertThat(error).isInstanceOf(BusinessException.class))
                .verify();
        assertThatThrownBy(() -> service.runBlocking(userId, taskId, request, "standard", key))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(runStore, progressService, labWorkflowExecutionService, executionClient);
    }
}
