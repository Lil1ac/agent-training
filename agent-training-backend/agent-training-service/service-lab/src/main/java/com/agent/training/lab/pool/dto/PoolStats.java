package com.agent.training.lab.pool.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 工作流 App 池统计：按 app_mode 的 idle/busy 数量及槽位列表（可选）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PoolStats {

    private String appMode;
    private int idleCount;
    private int busyCount;
    /** 槽位列表（管理 API 可选返回） */
    private List<PoolSlotDTO> slots;
}
