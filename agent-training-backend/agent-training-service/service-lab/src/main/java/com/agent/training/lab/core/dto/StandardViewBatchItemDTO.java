package com.agent.training.lab.core.dto;

import lombok.Data;

/**
 * 批量视图返回项（轻量级，只包含前端需要的字段）
 */
@Data
public class StandardViewBatchItemDTO {
    private int currentStepIndex;
    private int totalSteps;
    private String status;
    /** 旧进度仅供回看，不能作为当前协议的完成记录。 */
    private boolean protocolOutdated;
}
