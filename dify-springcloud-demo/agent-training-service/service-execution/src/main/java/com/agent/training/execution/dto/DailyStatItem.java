package com.agent.training.execution.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 按日统计项，用于执行趋势折线图。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DailyStatItem {
    /** 日期 yyyy-MM-dd */
    private String date;
    /** 当日执行次数 */
    private long count;
    /** 当日成功数（可选） */
    private long succeeded;
    /** 当日失败数（可选） */
    private long failed;
    /** 当日停止数（可选） */
    private long stopped;
}
