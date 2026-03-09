package com.agent.training.lab.workflow.controller;

import com.agent.training.lab.workflow.entity.StudentWorkflow;
import com.agent.training.lab.workflow.service.StudentWorkflowService;
import com.agent.training.workflow.dto.StudentWorkflowChatRunDTO;
import com.agent.training.workflow.dto.StudentWorkflowDTO;
import com.agent.training.workflow.dto.StudentWorkflowRunDTO;
import com.agent.training.workflow.dto.TeacherProgressItem;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/student-workflow")
@RequiredArgsConstructor
@Slf4j
public class StudentWorkflowController {

    private final StudentWorkflowService studentWorkflowService;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @GetMapping("/list")
    public List<StudentWorkflowDTO> getStudentWorkflow(@RequestParam(required = false) String userId,
                                                       @RequestParam(required = false) UUID taskId) {
        UUID uuidUserId = userId != null ? UUID.fromString(userId) : null;
        return studentWorkflowService.getStudentWorkflowList(uuidUserId, taskId);
    }

    /**
     * 教师端：获取所有学生×任务进度列表（仅进度状态，不含 graphData）。taskId 可选。
     */
    @GetMapping("/teacher/progress-list")
    public List<TeacherProgressItem> getTeacherProgressList(
            @RequestParam(required = false) UUID taskId) {
        List<StudentWorkflowDTO> list = studentWorkflowService.getStudentWorkflowList(null, taskId);
        return list.stream()
                .map(dto -> new TeacherProgressItem(
                        dto.getUserId(),
                        dto.getTaskId(),
                        dto.getStatus(),
                        dto.getLastRunId()
                ))
                .toList();
    }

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
        StudentWorkflow entity = toEntity(workflowDTO);
        return studentWorkflowService.saveStudentWorkflow(entity);
    }

    @PostMapping("/execute")
    public StudentWorkflowRunDTO executeStudentWorkflow(@RequestBody StudentWorkflowRunDTO request) {
        return studentWorkflowService.executeStudentWorkflow(request);
    }

    @PostMapping(value = "/execute/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> executeStudentWorkflowStream(@RequestBody StudentWorkflowRunDTO request) {
        return studentWorkflowService.executeStudentWorkflowStream(request);
    }

    @PostMapping(value = "/execute/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> executeStudentWorkflowChatStream(@RequestBody StudentWorkflowChatRunDTO request) {
        return studentWorkflowService.executeStudentWorkflowChatStream(request);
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
