package com.agent.training.lab.common.options;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.UUID;

/**
 * 流式运行选项：继承 RunOptions，流式入口 runStream 使用。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RunStreamOptions extends RunOptions {
    public static RunStreamOptions workflow() {
        return workflow(true);
    }

    /** 自由实验传 false 不校验步骤；标准演练传 true */
    public static RunStreamOptions workflow(boolean requireStepValidation) {
        RunStreamOptions o = new RunStreamOptions();
        o.setRequireStepValidation(requireStepValidation);
        o.setExecutionMode("EXPERIMENT");
        o.setEnableSnapshots(false);
        return o;
    }

    public static RunStreamOptions standard(UUID standardStateId, Object hooksConfig) {
        RunStreamOptions o = new RunStreamOptions();
        o.setRequireStepValidation(true);
        o.setExecutionMode("STANDARD");
        o.setStandardStateId(standardStateId);
        o.setHooksConfig(hooksConfig);
        o.setEnableSnapshots(true);
        return o;
    }
}
