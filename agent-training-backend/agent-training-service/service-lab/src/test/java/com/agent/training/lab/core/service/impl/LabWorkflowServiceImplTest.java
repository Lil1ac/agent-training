package com.agent.training.lab.core.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.PoolErrorCodes;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.lab.common.console.LabWorkflowExecutionService;
import com.agent.training.lab.common.lock.WorkflowRunLockManager;
import com.agent.training.lab.common.options.RunOptions;
import com.agent.training.lab.common.options.RunStreamOptions;
import com.agent.training.lab.common.progress.StudentTaskProgressConverter;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.common.timeout.RunningWorkflowRegistry;
import com.agent.training.lab.core.validation.TaskConfigValidator;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LabWorkflowServiceImplTest {

    @Mock
    private StudentTaskProgressService progressService;
    @Mock
    private StandardStepValidator stepValidator;
    @Mock
    private TaskClient taskClient;
    @Mock
    private TaskConfigValidator taskConfigValidator;
    @Mock
    private LabWorkflowExecutionService labWorkflowExecutionService;
    @Mock
    private ExecutionClient executionClient;
    @Mock
    private WorkflowRunLockManager workflowRunLockManager;
    @Mock
    private WorkflowAppPoolService workflowAppPoolService;
    @Mock
    private RunningWorkflowRegistry runningWorkflowRegistry;

    private LabWorkflowServiceImpl service;
    private UUID userId;
    private UUID taskId;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        service = new LabWorkflowServiceImpl(
                progressService,
                stepValidator,
                taskClient,
                taskConfigValidator,
                labWorkflowExecutionService,
                executionClient,
                workflowRunLockManager,
                workflowAppPoolService,
                objectMapper,
                runningWorkflowRegistry,
                new StudentTaskProgressConverter(objectMapper)
        );
        userId = UUID.randomUUID();
        taskId = UUID.randomUUID();
        TaskDTO task = new TaskDTO();
        task.setId(taskId);
        task.setDifyAppMode("workflow");
        lenient().when(taskClient.getTaskById(taskId)).thenReturn(task);
        lenient().when(workflowRunLockManager.lockKeyForUser(userId.toString())).thenReturn("lock:" + userId);
        lenient().when(workflowRunLockManager.tryAcquire("lock:" + userId))
                .thenReturn(mock(WorkflowRunLockManager.LockHandle.class));
        lenient().when(workflowAppPoolService.allocate(eq(userId), eq("workflow")))
                .thenThrow(new BusinessException(PoolErrorCodes.APP_POOL_QUEUED, "queued"));
    }

    @Test
    void runBlockingPreservesQueuedErrorCode() {
        assertThatThrownBy(() -> service.runBlocking(
                userId,
                taskId,
                Map.of(),
                new DifyWorkflowRunRequest(),
                new RunOptions(),
                "experiment"
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(PoolErrorCodes.APP_POOL_QUEUED);
    }

    @Test
    void runStreamPreservesQueuedErrorCode() {
        StepVerifier.create(service.runStream(
                        userId,
                        taskId,
                        Map.of(),
                        new DifyWorkflowRunRequest(),
                        new RunStreamOptions(),
                        "experiment"
                ))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(BusinessException.class);
                    assertThat(((BusinessException) error).getErrorCode()).isEqualTo(PoolErrorCodes.APP_POOL_QUEUED);
                })
                .verify();
    }

    @Test
    void runStreamRejectsWhenRegistryAlreadyHasRunningWorkflow() {
        when(runningWorkflowRegistry.isRunning(userId)).thenReturn(true);

        StepVerifier.create(service.runStream(
                        userId,
                        taskId,
                        Map.of(),
                        new DifyWorkflowRunRequest(),
                        new RunStreamOptions(),
                        "experiment"
                ))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(BusinessException.class);
                    assertThat(((BusinessException) error).getErrorCode()).isEqualTo("workflow_running");
                })
                .verify();

        verify(workflowAppPoolService, never()).allocate(any(), any());
    }
}
