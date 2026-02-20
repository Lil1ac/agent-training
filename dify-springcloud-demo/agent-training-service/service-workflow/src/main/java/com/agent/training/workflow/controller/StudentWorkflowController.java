package com.agent.training.workflow.controller;

import com.agent.training.workflow.entity.StudentWorkflow;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import com.agent.training.workflow.dto.StudentWorkflowRunDTO;
import com.agent.training.workflow.service.StudentWorkflowService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.MediaType;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

import com.agent.training.common.model.ApiResponse;
import org.springframework.http.codec.ServerSentEvent;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.linpeilie.Converter;

@RestController
@RequestMapping("/api/student-workflow")
@Slf4j
public class StudentWorkflowController {

    @Autowired
    private StudentWorkflowService studentWorkflowService;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    // @Autowired
    // private Converter converter;

    @GetMapping("/list")
    public List<StudentWorkflowDTO> getStudentWorkflow(@RequestParam(required = false) String userId,
                                                       @RequestParam(required = false) UUID taskId) {
        UUID uuidUserId = userId != null ? UUID.fromString(userId) : null;
        return studentWorkflowService.getStudentWorkflowList(uuidUserId, taskId);
    }

    /**
     * 根据 userId 和 taskId 查询，若不存在则自动初始化
     */
    @GetMapping("/query")
    public StudentWorkflowDTO getOrCreateStudentWorkflow(@RequestParam("userId") String userId,
                                                         @RequestParam("taskId") UUID taskId) {
        UUID uuidUserId = UUID.fromString(userId);
        return studentWorkflowService.getOrCreateStudentWorkflow(uuidUserId, taskId);
    }

    @GetMapping("/{id}")
    public StudentWorkflowDTO getStudentWorkflowById(@PathVariable("id") UUID id) {
        return studentWorkflowService.getStudentWorkflowById(id);
    }

    @PostMapping("/save")
    public StudentWorkflowDTO saveStudentWorkflow(@RequestBody StudentWorkflowDTO workflowDTO) {
        // 控制器负责将输入 DTO 转换为实体
        // StudentWorkflow entity = converter.convert(workflowDTO, StudentWorkflow.class);
        StudentWorkflow entity = toEntity(workflowDTO);
        // Service 层返回输出 DTO
        return studentWorkflowService.saveStudentWorkflow(entity);
    }

    @PostMapping("/execute")
    public StudentWorkflowRunDTO executeStudentWorkflow(@RequestBody StudentWorkflowRunDTO request) {
        // Service 层直接返回输出 DTO，GlobalResponseAdvice 会将其封装在 ApiResponse 中
        return studentWorkflowService.executeStudentWorkflow(request);
    }

    /**
     * 流式执行学生工作流
     * @param request 请求参数
     * @return SSE流
     */
    @PostMapping(value = "/execute/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> executeStudentWorkflowStream(@RequestBody StudentWorkflowRunDTO request) {
        return studentWorkflowService.executeStudentWorkflowStream(request);
    }

    @GetMapping("/{id}/execution-result")
    public StudentWorkflowRunDTO getExecutionResult(@PathVariable("id") UUID id) {
        return studentWorkflowService.getExecutionResult(id);
    }

    @DeleteMapping("/{id}")
    public Boolean deleteStudentWorkflow(@PathVariable("id") UUID id) {
        return studentWorkflowService.deleteStudentWorkflow(id);
    }

    private StudentWorkflow toEntity(StudentWorkflowDTO dto) {
        if (dto == null) return null;
        StudentWorkflow entity = new StudentWorkflow();
        entity.setId(dto.getId());
        entity.setUserId(dto.getUserId());
        entity.setTaskId(dto.getTaskId());
        entity.setName(dto.getName());
        entity.setHash(dto.getHash());
        entity.setLastRunId(dto.getLastRunId());
        entity.setStatus(dto.getStatus());
        
        try {
            if (dto.getGraphData() != null) {
                entity.setGraphData(objectMapper.writeValueAsString(dto.getGraphData()));
            }
            if (dto.getCompletedSteps() != null) {
                entity.setCompletedSteps(objectMapper.writeValueAsString(dto.getCompletedSteps()));
            }
        } catch (Exception e) {
            log.error("将 DTO 字段转换为实体 JSON 时出错", e);
        }
        
        return entity;
    }
}
