package com.agent.training.lab.core;

import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.execution.client.ExecutionClient;
import com.agent.training.lab.common.console.LabWorkflowExecutionService;
import com.agent.training.lab.common.progress.StudentTaskProgressConverter;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.runtime.*;
import com.agent.training.lab.common.step.StandardStepValidator;
import com.agent.training.lab.core.dto.LabRunRequest;
import com.agent.training.lab.core.evaluation.MeetingNotesEvaluationStore;
import com.agent.training.lab.core.service.impl.LabWorkflowServiceImpl;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.lab.common.runtime.WorkflowRunRequest;
import com.agent.training.lab.common.runtime.WorkflowRunResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LabRunPreparationTest {
    private final UUID user = UUID.randomUUID();
    private final UUID taskId = UUID.randomUUID();
    private final ObjectMapper mapper = new ObjectMapper();
    private final TaskClient tasks = mock(TaskClient.class);
    private final StudentTaskProgressService progress = mock(StudentTaskProgressService.class);
    private final WorkflowRunAdmissionService admission = mock(WorkflowRunAdmissionService.class);
    private final WorkflowRunStore store = mock(WorkflowRunStore.class);
    private final WorkflowResourceAuthorization resources = mock(WorkflowResourceAuthorization.class);
    private final LabWorkflowExecutionService engine = mock(LabWorkflowExecutionService.class);
    private final StandardStepValidator steps = mock(StandardStepValidator.class);
    private final LabServiceImpl lab;
    private final TaskDTO task = new TaskDTO();

    LabRunPreparationTest() {
        task.setId(taskId);
        task.setWorkflowMode("chat");
        when(tasks.getTaskById(taskId)).thenReturn(task);
        when(admission.admit(eq(user), eq(taskId), anyString(), eq(task), anyMap(), any(), any()))
                .thenReturn(new WorkflowRun.Admission(mock(WorkflowRun.class), true));
        when(engine.replayStream(any())).thenReturn(Flux.empty());
        var response = new WorkflowRunResponse();
        response.setStatus("succeeded");
        var stored = mock(WorkflowRun.class);
        when(stored.receipt()).thenReturn(new WorkflowRun.Receipt(UUID.randomUUID(), WorkflowRun.Status.SUCCEEDED,
                1, false, false));
        when(store.find(any(UUID.class), eq(user), eq("experiment"))).thenReturn(stored);
        when(engine.replayBlocking(any()))
                .thenReturn(new WorkflowRun.BlockingResult(UUID.randomUUID(), response));
        var converter = new StudentTaskProgressConverter();
        var student = mock(StudentWorkflowEngine.class);
        var bindings = new StudentWorkflowEngine.Bindings(Map.of(), Map.of());
        when(student.prepareAdmission(eq(user), eq(taskId), anyMap(), anyMap(), anyBoolean()))
                .thenReturn(new StudentWorkflowEngine.Prepared(null, null, bindings, List.of(), Workload.INTERACTIVE));
        var workflows = new LabWorkflowServiceImpl(progress, steps, tasks, resources, admission, engine,
                mock(ExecutionClient.class), mapper, converter, student);
        lab = new LabServiceImpl(workflows, progress, tasks, steps, mapper,
                converter, store, engine, mock(WorkflowRunStopService.class), mock(MeetingNotesEvaluationStore.class),
                mock(NodeCapabilities.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"workflow-stream", "chat-stream", "blocking"})
    void allEntrypointsFreezeConversationAndTypedInputs(String operation) throws Exception {
        var request = request();
        String original = mapper.writeValueAsString(request);
        invoke(operation, request);
        var payload = ArgumentCaptor.forClass(WorkflowRunQueueStore.Payload.class);
        var graph = ArgumentCaptor.forClass(Map.class);
        verify(admission).admit(eq(user), eq(taskId), eq("experiment"), eq(task), graph.capture(), any(), payload.capture());
        assertThat(payload.getValue().appMode()).isEqualTo("chat");
        var wire = payload.getValue().request();
        assertThat(wire.getInputs()).isEqualTo(Map.of("count", 0, "enabled", false, "query", "hello"));
        assertThat(wire.getQuery()).isEqualTo("hello");
        assertThat(wire.getConversationId()).isEqualTo("conversation");
        assertThat(wire.getParentMessageId()).isEqualTo("parent-message");
        assertThat(graph.getValue()).isEqualTo(request.getGraph());
        assertThat(mapper.writeValueAsString(request)).isEqualTo(original);
        verify(tasks, times(1)).getTaskById(taskId);
        verify(resources).authorize(eq(user), eq(graph.getValue()));
    }

    @Test
    void normalWorkflowDoesNotRemoveInputsNamedQueryOrFiles() {
        task.setWorkflowMode("workflow");
        invoke("workflow-stream", request());
        var payload = ArgumentCaptor.forClass(WorkflowRunQueueStore.Payload.class);
        verify(admission).admit(eq(user), eq(taskId), eq("experiment"), eq(task), anyMap(), any(), payload.capture());
        var inputs = (Map<?, ?>) payload.getValue().request().getInputs();
        assertThat(inputs.containsKey("query")).isTrue();
        assertThat(inputs.containsKey("files")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"workflow-stream", "chat-stream", "blocking"})
    void duplicateRequestReplaysBeforeLookingUpChangedTaskOrPreparingGraph(String operation) {
        var request = request();
        request.setRequestId(UUID.randomUUID());
        var run = mock(WorkflowRun.class);
        when(store.findExisting(eq(user), eq(taskId), eq("experiment"), any())).thenReturn(run);
        when(engine.replayStream(run)).thenReturn(Flux.empty());
        var response = new WorkflowRunResponse();
        response.setStatus("succeeded");
        when(engine.replayBlocking(run)).thenReturn(new WorkflowRun.BlockingResult(UUID.randomUUID(), response));
        invoke(operation, request);
        verifyNoInteractions(tasks, resources, admission);
    }

    private LabRunRequest request() {
        var request = new LabRunRequest();
        request.setGraph(Map.of("nodes", List.of(Map.of("id", "start")), "edges", List.of()));
        var inputs = new LinkedHashMap<String, Object>();
        inputs.put("query", "system-key");
        inputs.put("files", "system-files");
        inputs.put("count", 0);
        inputs.put("enabled", false);
        inputs.put("missing", null);
        inputs.put("empty", "  ");
        request.setInputs(inputs);
        request.setQuery("hello");
        request.setConversationId("conversation");
        request.setParentMessageId("parent-message");
        return request;
    }

    private void invoke(String operation, LabRunRequest request) {
        switch (operation) {
            case "workflow-stream" -> lab.runStream(user, taskId, request, "experiment").blockLast();
            case "chat-stream" -> lab.runChatStream(user, taskId, request, "experiment").blockLast();
            case "blocking" -> lab.runBlocking(user, taskId, request, "experiment");
            default -> throw new IllegalArgumentException(operation);
        }
    }
}
