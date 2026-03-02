package com.agent.training.lab.workflow.service;

import com.agent.training.lab.workflow.entity.StudentWorkflow;
import com.agent.training.workflow.dto.StudentWorkflowChatRunDTO;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import com.agent.training.workflow.dto.StudentWorkflowRunDTO;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

public interface StudentWorkflowService {

    Flux<ServerSentEvent<String>> executeStudentWorkflowStream(StudentWorkflowRunDTO runDTO);

    /**
     * 聊天工作流多轮对话流式执行（独立端点，复用 SSE 解析与审计逻辑）。
     */
    Flux<ServerSentEvent<String>> executeStudentWorkflowChatStream(StudentWorkflowChatRunDTO runDTO);

    List<StudentWorkflowDTO> getStudentWorkflowList(UUID userId, UUID taskId);

    StudentWorkflowDTO getOrCreateStudentWorkflow(UUID userId, UUID taskId);

    StudentWorkflowDTO getStudentWorkflowById(UUID id);

    StudentWorkflowDTO saveStudentWorkflow(StudentWorkflow workflow);

    StudentWorkflowRunDTO executeStudentWorkflow(StudentWorkflowRunDTO runDTO);

    boolean deleteStudentWorkflow(UUID id);

    StudentWorkflowRunDTO getExecutionResult(UUID id);
}
