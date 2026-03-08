package com.dify.infra.console.converter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Dify 工作流 DSL 转换器
 * 
 * 变更说明：
 * 彻底废弃后端硬编码映射，实现“前端全量产出 DSL，后端透明存储与转发”。
 * 后端不再修改节点结构、ID 或业务数据，仅作为 Pass-Through 通道。
 */
@Slf4j
@Component
public class DifyWorkflowConverter {

    /**
     * 将前端图数据透传为 Dify DSL
     * 仅做必要的结构提取和 Edge Handle 安全补全
     *
     * @param sourceGraph 前端传递的 graph 数据
     * @return Dify 识别的 graph 数据
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> convertToDifyDSL(Map<String, Object> sourceGraph) {
        if (sourceGraph == null) {
            return Collections.emptyMap();
        }
        log.info("接收到前端图数据，准备透传处理...");

        // 1. 结构提取：自动剥离外层包装 (workflow -> graph 或 直接 graph)
        Map<String, Object> actualGraph = sourceGraph;
        
        // 情况 A: { workflow: { graph: ... } } (旧导出格式)
        if (sourceGraph.containsKey("workflow")) {
            Object workflowObj = sourceGraph.get("workflow");
            if (workflowObj instanceof Map) {
                Map<String, Object> workflow = (Map<String, Object>) workflowObj;
                if (workflow.containsKey("graph")) {
                    actualGraph = (Map<String, Object>) workflow.get("graph");
                }
            }
        } 
        // 情况 B: { graph: { nodes: ... }, features: ... } (新全量存储格式)
        else if (sourceGraph.containsKey("graph")) {
            Object graphObj = sourceGraph.get("graph");
            if (graphObj instanceof Map) {
                actualGraph = (Map<String, Object>) graphObj;
            }
        }

        // 2. Edge 安全网：确保 sourceHandle 和 targetHandle 存在
        // 虽然前端承诺会传，但后端作为最后一道防线，防止 Dify 引擎因缺失 Handle 而报错
        if (actualGraph.containsKey("edges")) {
            Object edgesObj = actualGraph.get("edges");
            if (edgesObj instanceof List) {
                List<Map<String, Object>> edges = (List<Map<String, Object>>) edgesObj;
                for (Map<String, Object> edge : edges) {
                    edge.putIfAbsent("sourceHandle", "source");
                    edge.putIfAbsent("targetHandle", "target");
                }
            }
        }
        
        // 3. 视口 (Viewport) 默认值处理 (可选)
        if (!actualGraph.containsKey("viewport")) {
             Map<String, Object> defaultViewport = new HashMap<>();
             defaultViewport.put("x", 0);
             defaultViewport.put("y", 0);
             defaultViewport.put("zoom", 1);
             actualGraph.put("viewport", defaultViewport);
        }

        log.info("透传处理完成，Nodes数量: {}", 
            actualGraph.containsKey("nodes") ? ((List<?>)actualGraph.get("nodes")).size() : 0);
            
        return actualGraph;
    }
}
