package com.agent.training.lab.common.console;

import com.dify.infra.console.client.DifyWorkflowClient;
import com.dify.infra.console.converter.DifyWorkflowConverter;
import com.dify.infra.console.model.DifyWorkflowDraft;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 统一 Console 草稿同步：标准模式与实验台共用。
 * 获取 Dify 当前 draft hash → 转图 → 设置 conversation_variables（chatflow 时）→ 同步。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConsoleDraftSyncService {

    private final DifyWorkflowClient difyWorkflowClient;
    private final DifyWorkflowConverter difyWorkflowConverter;

    /**
     * 将图数据同步到 Dify Console 草稿，供后续 draft/run 使用。
     *
     * @param difyAppId 分配的 Dify App ID
     * @param graph     前端/进度中的图（含 conversation_variables 时在 advanced-chat 下会带过去）
     * @param appMode   workflow | advanced-chat
     */
    public void syncDraft(String difyAppId, Map<String, Object> graph, String appMode) {
        String hash = null;
        try {
            DifyWorkflowDraft draft = difyWorkflowClient.getWorkflowDraft(difyAppId);
            if (draft != null) hash = draft.getHash();
        } catch (Exception e) {
            log.warn("获取 Dify 草稿失败，将无 Hash 同步: {}", e.getMessage());
        }

        DifyWorkflowDraft sync = new DifyWorkflowDraft();
        sync.setGraph(difyWorkflowConverter.convertToDifyDSL(graph));
        sync.setFeatures(Map.of());
        if (hash != null) sync.setHash(hash);
        sync.setConversationVariables(
                WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(appMode)
                        ? conversationVariablesFromGraph(graph)
                        : Collections.emptyList());

        difyWorkflowClient.syncWorkflowDraft(difyAppId, sync);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> conversationVariablesFromGraph(Map<String, Object> graph) {
        if (graph == null) return Collections.emptyList();
        if (graph.get("conversation_variables") instanceof List) return (List<Object>) graph.get("conversation_variables");
        Object inner = graph.get("graph");
        if (inner instanceof Map && ((Map<?, ?>) inner).get("conversation_variables") instanceof List)
            return (List<Object>) ((Map<?, ?>) inner).get("conversation_variables");
        return Collections.emptyList();
    }
}
