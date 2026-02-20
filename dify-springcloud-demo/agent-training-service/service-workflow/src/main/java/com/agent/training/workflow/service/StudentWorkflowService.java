package com.agent.training.workflow.service;

import com.agent.training.workflow.entity.StudentWorkflow;
import com.agent.training.workflow.dto.StudentWorkflowRunDTO;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import org.springframework.http.codec.ServerSentEvent;
import java.util.List;
import java.util.UUID;

import reactor.core.publisher.Flux;

/**
 * 学生工作流服务接口
 * 提供学生工作流的查询、创建、执行、同步等核心能力
 */
public interface StudentWorkflowService {

    /**
     * 执行学生工作流（流式）
     * @param runDTO 执行请求参数
     * @return 执行结果流 (SSE)
     */
    Flux<ServerSentEvent<String>> executeStudentWorkflowStream(StudentWorkflowRunDTO runDTO);

    /**
     * 根据用户ID和任务ID获取学生工作流列表
     * @param userId 用户唯一标识
     * @param taskId 任务唯一标识
     * @return 符合条件的学生工作流列表DTO
     */
    List<StudentWorkflowDTO> getStudentWorkflowList(UUID userId, UUID taskId);

    /**
     * 获取或创建学生工作流
     * 若已存在则返回现有工作流，否则新建
     * @param userId 用户唯一标识
     * @param taskId 任务唯一标识
     * @return 学生工作流DTO
     */
    StudentWorkflowDTO getOrCreateStudentWorkflow(UUID userId, UUID taskId);

    /**
     * 根据工作流ID查询学生工作流
     * @param id 工作流唯一标识
     * @return 学生工作流DTO
     */
    StudentWorkflowDTO getStudentWorkflowById(UUID id);

    /**
     * 保存学生工作流
     * @param workflow 待保存的工作流实体
     * @return 保存后的工作流DTO
     */
    StudentWorkflowDTO saveStudentWorkflow(StudentWorkflow workflow);

    /**
     * 执行学生工作流
     * @param runDTO 执行请求参数
     * @return 执行结果DTO
     */
    StudentWorkflowRunDTO executeStudentWorkflow(StudentWorkflowRunDTO runDTO);

    /**
     * 删除指定ID的学生工作流
     * @param id 工作流唯一标识
     * @return 删除成功返回true，否则false
     */
    boolean deleteStudentWorkflow(UUID id);

    /**
     * 获取工作流执行结果
     * @param id 工作流唯一标识
     * @return 执行结果DTO
     */
    StudentWorkflowRunDTO getExecutionResult(UUID id);
}
