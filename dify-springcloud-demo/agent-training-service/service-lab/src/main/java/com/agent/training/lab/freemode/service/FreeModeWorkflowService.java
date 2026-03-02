package com.agent.training.lab.freemode.service;

import com.agent.training.workflow.dto.StudentWorkflowRunDTO;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

/**
 * 自由实验模式工作流服务 — 基于 Dify Training API 直接执行。
 * <p>
 * 与原 StudentWorkflowService 的区别：
 * <ul>
 *   <li>不需要 Dify App / Draft / API Key</li>
 *   <li>传入学生编排的 graph JSON + inputs，直接调用 Dify 内部引擎执行</li>
 *   <li>保留完整的执行审计（execution_trace）</li>
 * </ul>
 */
public interface FreeModeWorkflowService {

    /**
     * 流式执行学生编排的工作流（SSE）。
     *
     * @param runDTO 包含 userId、taskId、graph（完整的 nodes+edges）、inputs
     * @return SSE 事件流
     */
    Flux<ServerSentEvent<String>> executeStream(StudentWorkflowRunDTO runDTO);

    /**
     * 阻塞执行学生编排的工作流，返回完整结果。
     *
     * @param runDTO 包含 userId、taskId、graph、inputs
     * @return 执行结果（含 status、outputs、traceId 等）
     */
    StudentWorkflowRunDTO executeBlocking(StudentWorkflowRunDTO runDTO);
}
