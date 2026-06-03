package com.agent.training.lab.common.timeout;

import java.util.List;
import java.util.UUID;

/**
 * 运行中工作流登记，用于超时熔断扫描。
 */
public interface RunningWorkflowRegistry {

    /**
     * 登记一次流式 run 开始。key 为 userId（单用户同时仅允许一次 run）。
     */
    void register(RunningWorkflowRegistration registration);

    /**
     * 收到 Dify 流式事件中的 task_id 时更新，以便超时任务能调用 stop。
     */
    void updateDifyTaskId(UUID userId, String difyTaskId);

    /**
     * run 结束或 stop 时注销。
     */
    void unregister(UUID userId);

    /**
     * 当前用户是否已有登记中的流式运行（与 register/unregister 一致）。
     */
    boolean isRunning(UUID userId);

    /**
     * 按用户读取当前运行登记，供超时/强制释放定位池槽位。
     */
    RunningWorkflowEntry get(UUID userId);

    /**
     * 列出已超过给定分钟数的运行中任务（用于定时熔断）。
     */
    List<RunningWorkflowEntry> listTimedOut(int timeoutMinutes);
}
