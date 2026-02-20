package com.agent.training.task.dto;

import lombok.Data;
import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * 图形控制配置 DTO
 */
@Data
public class GraphConfigDTO implements Serializable {
    
    /**
     * 节点特定配置 (Key: Node ID)
     */
    private Map<String, NodeConfig> nodes;

    /**
     * 默认规则配置 (Key: Node Type)
     */
    private Map<String, NodeConfig> defaultRules;

    /**
     * 全局配置
     */
    private GlobalConfig global;

    @Data
    public static class NodeConfig implements Serializable {
        /**
         * 是否锁定位置（禁止移动）
         */
        private Boolean lockPosition;

        /**
         * 是否允许删除（节点级控制）
         */
        private Boolean allowDelete;

        /**
         * 允许编辑的字段列表
         */
        private List<String> editableFields;
    }

    @Data
    public static class GlobalConfig implements Serializable {
        /**
         * 是否允许添加新节点
         */
        private Boolean allowAddNode;

        /**
         * 是否允许删除节点
         */
        private Boolean allowDeleteNode;

        /**
         * 是否允许修改连线
         */
        private Boolean allowChangeEdge;
    }
}
