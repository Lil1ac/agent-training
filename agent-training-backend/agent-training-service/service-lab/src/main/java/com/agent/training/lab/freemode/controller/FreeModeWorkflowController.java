package com.agent.training.lab.freemode.controller;

import com.agent.training.lab.freemode.service.FreeModeWorkflowService;
import com.agent.training.workflow.dto.StudentWorkflowRunDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

/**
 * 自由实验模式 Controller。
 * <p>
 * 学生在画布上编排工作流，前端把完整的 graph JSON 传过来，
 * 后端直接调用 Dify 内部引擎执行，不经过 Dify 的 App / Draft / Publish。
 */
@RestController
@RequestMapping("/api/free-mode")
@RequiredArgsConstructor
@Slf4j
public class FreeModeWorkflowController {

    private final FreeModeWorkflowService freeModeWorkflowService;

    /**
     * 阻塞执行工作流，返回完整结果。
     */
    @PostMapping("/execute")
    public StudentWorkflowRunDTO executeBlocking(@RequestBody StudentWorkflowRunDTO request) {
        return freeModeWorkflowService.executeBlocking(request);
    }

    /**
     * 流式执行工作流，返回 SSE 事件流。
     */
    @PostMapping(value = "/execute/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> executeStream(@RequestBody StudentWorkflowRunDTO request) {
        return freeModeWorkflowService.executeStream(request);
    }
}
