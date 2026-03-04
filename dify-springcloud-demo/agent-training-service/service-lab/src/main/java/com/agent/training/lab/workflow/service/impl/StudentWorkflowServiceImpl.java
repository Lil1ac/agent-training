package com.agent.training.lab.workflow.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.execution.dto.ExecutionTraceDTO;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.common.options.RunOptions;
import com.agent.training.lab.common.options.RunStreamOptions;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.service.LabWorkflowService;
import com.agent.training.lab.workflow.entity.StudentWorkflow;
import com.agent.training.lab.workflow.service.StudentWorkflowService;
import com.agent.training.lab.workflow.service.validation.TaskConfigValidator;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.workflow.dto.StudentWorkflowChatRunDTO;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import com.agent.training.workflow.dto.StudentWorkflowRunDTO;
import com.dify.infra.console.request.DifyWorkflowRunRequest;
import com.dify.infra.console.response.DifyWorkflowRunResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 实验台门面：委托 LabWorkflowService，保持对外 API 不变。
 * 聊天工作流（advanced-chat）的自带输入在 Dify DSL 中为 sys.query、sys.files，仅通过请求顶层 query/files 传入，不放入 inputs。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StudentWorkflowServiceImpl implements StudentWorkflowService {

    /** 聊天工作流内置变量名，对应 Dify DSL 的 sys.query、sys.files，不放入 inputs */
    private static final Set<String> CHAT_SYS_INPUT_KEYS = Set.of("query", "files");

    private final LabWorkflowService labWorkflowService;
    private final StudentTaskProgressService progressService;
    private final TaskClient taskClient;
    private final TaskConfigValidator taskConfigValidator;
    private final ObjectMapper objectMapper;

    @Override
    public List<StudentWorkflowDTO> getStudentWorkflowList(UUID userId, UUID taskId) {
        return labWorkflowService.listProgress(userId, taskId).stream().map(this::toDTO).toList();
    }

    @Override
    public StudentWorkflowDTO getOrCreateStudentWorkflow(UUID userId, UUID taskId) {
        TaskDTO task = taskClient.getTaskById(taskId);
        StudentTaskProgress progress = labWorkflowService.getOrCreateProgress(userId, taskId, task);
        StudentWorkflowDTO dto = toDTO(progress);
        if (Boolean.TRUE.equals(progressService.isGraphEmpty(progress.getGraphData())) && task != null && task.getTemplateGraph() != null) {
            dto.setGraphData(task.getTemplateGraph());
        } else {
            // 进度已有图数据时，仍从任务模板补全 conversation_variables（用答案覆盖模板后任务已更新，旧进度可能没有全局变量）
            ensureConversationVariablesFromTask(dto, task);
        }
        return dto;
    }

    @Override
    public StudentWorkflowDTO getStudentWorkflowById(UUID id) {
        StudentTaskProgress progress = labWorkflowService.getProgressById(id);
        if (progress == null) throw new BusinessException("workflow_not_found", "未找到学生工作流: " + id);
        return toDTO(progress);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public StudentWorkflowDTO saveStudentWorkflow(StudentWorkflow workflow) {
        if (workflow.getTaskId() == null && workflow.getId() != null) {
            StudentTaskProgress existing = progressService.getById(workflow.getId());
            if (existing != null) {
                workflow.setTaskId(existing.getTaskId());
                if (workflow.getUserId() == null) workflow.setUserId(existing.getUserId());
            }
        }
        if (workflow.getTaskId() == null) throw new BusinessException("bad_request", "taskId 不能为空");
        TaskDTO task = taskClient.getTaskById(workflow.getTaskId());
        if (task == null) throw new BusinessException("task_not_found", "未找到任务: " + workflow.getTaskId());
        if (workflow.getGraphData() != null) {
            try {
                Map<String, Object> graph = objectMapper.readValue(workflow.getGraphData(), Map.class);
                taskConfigValidator.validate(task, graph);
            } catch (BusinessException e) { throw e; }
            catch (Exception e) { throw new BusinessException("bad_graph_data", "graphData 解析失败: " + e.getMessage()); }
        }
        StudentTaskProgress progress = workflow.getId() != null ? labWorkflowService.getProgressById(workflow.getId()) : labWorkflowService.getProgress(workflow.getUserId(), workflow.getTaskId());
        if (progress == null) progress = labWorkflowService.getOrCreateProgress(workflow.getUserId(), workflow.getTaskId(), task);
        String graphData = workflow.getGraphData();
        labWorkflowService.saveGraph(progress, graphData);
        progress.setGraphData(graphData);
        progress.setName(workflow.getName());
        progressService.updateProgress(progress);
        return toDTO(labWorkflowService.getProgress(workflow.getUserId(), workflow.getTaskId()));
    }

    @Override
    public StudentWorkflowRunDTO executeStudentWorkflow(StudentWorkflowRunDTO runDTO) {
        DifyWorkflowRunRequest request = new DifyWorkflowRunRequest();
        request.setInputs(runDTO.getInputs());
        request.setResponseMode("blocking");
        request.setUser(runDTO.getUserId().toString());
        // 自由实验不校验标准步骤协议，传 false
        DifyWorkflowRunResponse res = labWorkflowService.runBlocking(
                runDTO.getUserId(), runDTO.getTaskId(), runDTO.getGraph(), request, RunOptions.workflow(false));
        if (res == null) throw new BusinessException("workflow_execution_failed", "Dify 返回了空结果");
        String status = res.getStatus() != null ? res.getStatus().toUpperCase() : "FAILED";
        if ("FAILED".equals(status)) {
            throw new BusinessException("workflow_execution_failed", res.getError() != null ? res.getError() : "工作流执行失败");
        }
        StudentTaskProgress progress = labWorkflowService.getProgress(runDTO.getUserId(), runDTO.getTaskId());
        return toRunDTO((ExecutionTraceDTO) labWorkflowService.getExecutionResult(progress.getId()));
    }

    @Override
    public Flux<ServerSentEvent<String>> executeStudentWorkflowStream(StudentWorkflowRunDTO runDTO) {
        DifyWorkflowRunRequest request = new DifyWorkflowRunRequest();
        request.setInputs(runDTO.getInputs());
        request.setResponseMode("streaming");
        request.setUser(runDTO.getUserId().toString());
        // 自由实验不校验标准步骤协议，传 false
        return labWorkflowService.runStream(
                runDTO.getUserId(), runDTO.getTaskId(), runDTO.getGraph(), request, RunStreamOptions.workflow(false));
    }

    @Override
    public Flux<ServerSentEvent<String>> executeStudentWorkflowChatStream(StudentWorkflowChatRunDTO runDTO) {
        DifyWorkflowRunRequest request = new DifyWorkflowRunRequest();
        // 聊天模式下 query/files 只通过顶层字段传给 Dify，对应工作流内的 {#sys.query#} / sys.files，不放入 inputs
        request.setQuery(runDTO.getQuery() != null ? runDTO.getQuery() : "");
        request.setFiles(runDTO.getFiles() != null ? runDTO.getFiles() : Collections.emptyList());
        request.setInputs(chatInputsWithoutQueryAndFiles(runDTO.getInputs()));
        request.setConversationId(runDTO.getConversationId());
        request.setParentMessageId(runDTO.getParentMessageId());
        request.setResponseMode("streaming");
        request.setUser(runDTO.getUserId().toString());
        // 自由实验不校验标准步骤协议，传 false
        return labWorkflowService.runChatStream(
                runDTO.getUserId(), runDTO.getTaskId(), runDTO.getGraph(), request, RunStreamOptions.workflow(false));
    }

    /**
     * 聊天工作流下，sys.query/sys.files 由请求顶层 query、files 提供，不从 inputs 传入。
     * 返回去掉 {@link #CHAT_SYS_INPUT_KEYS} 后的 inputs 副本。
     */
    private Map<String, Object> chatInputsWithoutQueryAndFiles(Object inputs) {
        Map<String, Object> map;
        if (inputs == null) {
            map = new HashMap<>();
        } else if (inputs instanceof Map) {
            map = new HashMap<>((Map<String, Object>) inputs);
        } else {
            map = objectMapper.convertValue(inputs, new TypeReference<Map<String, Object>>() {});
        }
        CHAT_SYS_INPUT_KEYS.forEach(map::remove);
        return map;
    }

    @Override
    public StudentWorkflowRunDTO getExecutionResult(UUID id) {
        return toRunDTO((ExecutionTraceDTO) labWorkflowService.getExecutionResult(id));
    }

    @Override
    public boolean deleteStudentWorkflow(UUID id) {
        return labWorkflowService.removeProgress(id);
    }

    /** 若任务模板带有 conversation_variables 而返回的 graphData 没有或为空，则从模板合并进去 */
    @SuppressWarnings("unchecked")
    private void ensureConversationVariablesFromTask(StudentWorkflowDTO dto, TaskDTO task) {
        if (task == null || task.getTemplateGraph() == null) return;
        Object templateVars = task.getTemplateGraph().get("conversation_variables");
        if (!(templateVars instanceof List) || ((List<?>) templateVars).isEmpty()) return;
        Object graphData = dto.getGraphData();
        if (!(graphData instanceof Map)) return;
        Map<String, Object> graphMap = (Map<String, Object>) graphData;
        Object existing = graphMap.get("conversation_variables");
        if (existing instanceof List && !((List<?>) existing).isEmpty()) return;
        graphMap.put("conversation_variables", templateVars);
        dto.setGraphData(graphMap);
    }

    private StudentWorkflowDTO toDTO(StudentTaskProgress p) {
        if (p == null) return null;
        StudentWorkflowDTO dto = new StudentWorkflowDTO();
        dto.setId(p.getId());
        dto.setUserId(p.getUserId());
        dto.setTaskId(p.getTaskId());
        dto.setName(p.getName());
        dto.setLastRunId(p.getLastRunId());
        dto.setStatus(p.getStatus());
        dto.setCreatedAt(p.getCreatedAt());
        dto.setUpdatedAt(p.getUpdatedAt());
        try {
            if (p.getGraphData() != null) dto.setGraphData(objectMapper.readValue(p.getGraphData(), Map.class));
            if (p.getCompletedSteps() != null) dto.setCompletedSteps(objectMapper.readValue(p.getCompletedSteps(), List.class));
        } catch (Exception e) { log.warn("进度转 DTO 解析 JSON 失败", e); }
        return dto;
    }

    private StudentWorkflowRunDTO toRunDTO(ExecutionTraceDTO trace) {
        if (trace == null) return null;
        StudentWorkflowRunDTO dto = new StudentWorkflowRunDTO();
        dto.setTraceId(trace.getId() != null ? trace.getId().toString() : null);
        dto.setRunId(trace.getRunId());
        dto.setStatus(trace.getStatus());
        dto.setDurationMs(trace.getDurationMs());
        dto.setInputs(trace.getInputs());
        dto.setOutputs(trace.getOutputs());
        dto.setUserId(trace.getUserId());
        dto.setTaskId(trace.getTaskId());
        return dto;
    }
}
