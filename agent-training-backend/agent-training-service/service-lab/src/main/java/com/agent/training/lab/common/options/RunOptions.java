package com.agent.training.lab.common.options;

import lombok.Data;

import java.util.UUID;

/**
 * 运行选项：区分标准 / 实验台，供 LabWorkflowService 执行时分支。
 */
@Data
public class RunOptions {
    private boolean requireStepValidation;
    private String executionMode;  // STANDARD | EXPERIMENT
    private UUID standardStateId;  // STANDARD 时 trace 用

    public static RunOptions workflow(boolean requireStepValidation) {
        RunOptions o = new RunOptions();
        o.setRequireStepValidation(requireStepValidation);
        o.setExecutionMode("EXPERIMENT");
        return o;
    }

    public static RunOptions workflow() {
        return workflow(true);
    }

    public static RunOptions standard(UUID standardStateId) {
        RunOptions o = new RunOptions();
        o.setRequireStepValidation(true);
        o.setExecutionMode("STANDARD");
        o.setStandardStateId(standardStateId);
        return o;
    }
}
