package com.agent.training.execution.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 按执行模式统计：标准演练 vs 自由实验。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StatsByModeResponse {
    private long standard;
    private long experiment;
}
