package com.agent.training.lab.common.console;

import com.dify.infra.console.client.DifyWorkflowClient;
import com.dify.infra.console.converter.DifyWorkflowConverter;
import com.dify.infra.console.model.DifyWorkflowDraft;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 统一 Console 草稿同步：标准模式与实验台共用。
 * 获取 Dify 当前 draft hash → 转图 → 设置 features/environment_variables/conversation_variables → 同步。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConsoleDraftSyncService {

    private static final ObjectMapper HASH_OBJECT_MAPPER = new ObjectMapper();

    static {
        HASH_OBJECT_MAPPER.configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    }

    private final DifyWorkflowClient difyWorkflowClient;
    private final DifyWorkflowConverter difyWorkflowConverter;
    private final Map<String, String> lastSyncedFingerprints = new ConcurrentHashMap<>();

    /**
     * 将图数据同步到 Dify Console 草稿，供后续 draft/run 使用。
     *
     * @param difyAppId 分配的 Dify App ID
     * @param graph     前端/进度中的图（含 conversation_variables 时在 advanced-chat 下会带过去）
     * @param appMode   workflow | advanced-chat
     */
    public void syncDraft(String difyAppId, Map<String, Object> graph, String appMode) {
        boolean advancedChat = WorkflowAppPool.APP_MODE_ADVANCED_CHAT.equals(appMode);
        DifyWorkflowDraft sync = new DifyWorkflowDraft();
        sync.setGraph(difyWorkflowConverter.convertToDifyDSL(graph));
        sync.setFeatures(featuresFromGraph(graph, advancedChat));
        sync.setEnvironmentVariables(environmentVariablesFromGraph(graph));
        sync.setConversationVariables(advancedChat ? conversationVariablesFromGraph(graph) : Collections.emptyList());

        String cacheKey = difyAppId + ":" + (appMode != null ? appMode : "");
        String fingerprint = fingerprint(sync);
        if (fingerprint.equals(lastSyncedFingerprints.get(cacheKey))) {
            log.debug("跳过 Dify 草稿同步，内容未变化: appId={}, appMode={}", difyAppId, appMode);
            return;
        }

        String hash = null;
        try {
            DifyWorkflowDraft draft = difyWorkflowClient.getWorkflowDraft(difyAppId);
            if (draft != null) hash = draft.getHash();
        } catch (Exception e) {
            log.warn("获取 Dify 草稿失败，将无 Hash 同步: {}", e.getMessage());
        }

        if (hash != null) sync.setHash(hash);

        difyWorkflowClient.syncWorkflowDraft(difyAppId, sync);
        lastSyncedFingerprints.put(cacheKey, fingerprint);
    }

    private static String fingerprint(DifyWorkflowDraft draft) {
        try {
            byte[] bytes = HASH_OBJECT_MAPPER.writeValueAsBytes(Map.of(
                    "graph", draft.getGraph() != null ? draft.getGraph() : Map.of(),
                    "features", draft.getFeatures() != null ? draft.getFeatures() : Map.of(),
                    "environmentVariables", draft.getEnvironmentVariables() != null
                            ? draft.getEnvironmentVariables()
                            : List.of(),
                    "conversationVariables", draft.getConversationVariables() != null
                            ? draft.getConversationVariables()
                            : List.of()
            ));
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 digest is not available", e);
        } catch (Exception e) {
            return Integer.toHexString(Arrays.hashCode(String.valueOf(draft).getBytes(StandardCharsets.UTF_8)));
        }
    }

    /** 前端已持有应用 features 时优先透传；仅历史 advanced-chat 数据缺省时补语音默认值。 */
    private static Map<String, Object> featuresFromGraph(Map<String, Object> graph, boolean advancedChat) {
        Map<String, Object> features = topLevelMap(graph, "features");
        if (features != null && !features.isEmpty()) return features;
        return advancedChat ? chatSpeechFeatures() : Map.of();
    }

    /** 聊天工作流：开启文字转语音与语音转文本（与 Dify App features DSL 一致） */
    private static Map<String, Object> chatSpeechFeatures() {
        Map<String, Object> tts = new LinkedHashMap<>();
        tts.put("enabled", true);
        tts.put("voice", "default");
        tts.put("language", "zh-Hans");
        tts.put("autoPlay", "enabled");
        Map<String, Object> stt = new LinkedHashMap<>();
        stt.put("enabled", true);
        Map<String, Object> features = new LinkedHashMap<>();
        features.put("text_to_speech", tts);
        features.put("speech_to_text", stt);
        return features;
    }

    private static List<Object> conversationVariablesFromGraph(Map<String, Object> graph) {
        return topLevelList(graph, "conversation_variables");
    }

    private static List<Object> environmentVariablesFromGraph(Map<String, Object> graph) {
        return topLevelList(graph, "environment_variables");
    }

    @SuppressWarnings("unchecked")
    private static List<Object> topLevelList(Map<String, Object> graph, String key) {
        if (graph == null) return Collections.emptyList();
        Object direct = graph.get(key);
        if (direct instanceof List) return (List<Object>) direct;
        Object workflow = graph.get("workflow");
        if (workflow instanceof Map && ((Map<?, ?>) workflow).get(key) instanceof List) {
            return (List<Object>) ((Map<?, ?>) workflow).get(key);
        }
        Object inner = graph.get("graph");
        if (inner instanceof Map && ((Map<?, ?>) inner).get(key) instanceof List) {
            return (List<Object>) ((Map<?, ?>) inner).get(key);
        }
        return Collections.emptyList();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> topLevelMap(Map<String, Object> graph, String key) {
        if (graph == null) return Collections.emptyMap();
        Object direct = graph.get(key);
        if (direct instanceof Map) return (Map<String, Object>) direct;
        Object workflow = graph.get("workflow");
        if (workflow instanceof Map && ((Map<?, ?>) workflow).get(key) instanceof Map) {
            return (Map<String, Object>) ((Map<?, ?>) workflow).get(key);
        }
        Object inner = graph.get("graph");
        if (inner instanceof Map && ((Map<?, ?>) inner).get(key) instanceof Map) {
            return (Map<String, Object>) ((Map<?, ?>) inner).get(key);
        }
        return Collections.emptyMap();
    }
}
