package com.agent.training.execution.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BadCaseStatItem {
    /** 标签枚举值：logic_hallucination / retrieval_fail / format_error / timeout / other */
    private String tag;
    private long count;
}
