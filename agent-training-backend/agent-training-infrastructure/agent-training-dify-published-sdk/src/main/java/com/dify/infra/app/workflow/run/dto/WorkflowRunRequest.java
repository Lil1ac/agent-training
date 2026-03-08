package com.dify.infra.app.workflow.run.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 执行 Workflow 请求体（service-api）。
 * <p>
 * 对应 API：POST /v1/workflows/run 或 POST /v1/workflows/:workflow_id/run。
 * 若设置 traceId，SDK 会自动添加 X-Trace-Id Header（与业务 trace 打通）。
 * </p>
 */
@Data
public class WorkflowRunRequest {

    /** 应用定义的输入变量键值对；文件类型变量需使用 {@link WorkflowInputFile} 格式放入 inputs 对应 key。 */
    private Map<String, Object> inputs;

    /** 响应模式：streaming（流式 SSE）或 blocking（阻塞等待完整结果）。 */
    @JsonProperty("response_mode")
    private String responseMode;

    /** 用户标识，应用内唯一；stop、logs 等接口依赖与本次 run 一致。 */
    private String user;

    /** 可选文件列表（与 inputs 中的文件变量互补，具体以 Dify 实际解析为准）。 */
    private List<WorkflowInputFile> files;

    /** 链路追踪 ID；有值时 SDK 会设置 X-Trace-Id Header。 */
    @JsonProperty("trace_id")
    private String traceId;
}
