package com.agent.training.lab.standard.hook;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 实训 Hook 引擎：执行前/执行后注入与质检逻辑。
 * Pre-Hook: 如 INJECT_CONSTRAINT 为 Prompt 追加实验约束；
 * Post-Hook: 如 SUMMARY_RATIO_CHECK 检查摘要与原文字数比例。
 */
@Component
@Slf4j
public class HookEngine {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\w+)\\}");

    /**
     * 执行 Pre-Hooks，修改即将发给 Dify 的 inputs。
     *
     * @param inputs      原始 inputs（可为 null，会复制后修改）
     * @param hooksConfig 来自 standard_step_protocol.hooks.pre，格式 List<Map{type, params}>
     * @return HookResult，modifiedInputs 为应用后的 inputs，warnings 为空
     */
    public HookResult applyPreHooks(Map<String, Object> inputs, Object hooksConfig) {
        if (hooksConfig == null) return HookResult.empty();
        List<?> preList = asList(hooksConfig);
        if (preList.isEmpty()) return HookResult.empty();

        Map<String, Object> mutable = inputs == null ? new LinkedHashMap<>() : new LinkedHashMap<>(inputs);

        for (Object item : preList) {
            Map<String, Object> hook = asMap(item);
            if (hook == null) continue;
            String type = String.valueOf(hook.get("type"));
            Map<String, Object> params = asMap(hook.get("params"));
            if ("INJECT_CONSTRAINT".equals(type) && params != null) {
                String suffix = (String) params.get("suffix");
                if (suffix != null && !suffix.isBlank()) {
                    injectConstraint(mutable, suffix);
                }
            }
        }

        HookResult result = new HookResult();
        result.setModifiedInputs(mutable);
        return result;
    }

    /**
     * 执行 Post-Hooks，检查 outputs 并产生警告。
     *
     * @param outputs     工作流最终 outputs（可为 null）
     * @param hooksConfig 来自 standard_step_protocol.hooks.post
     * @param inputs      运行时的 inputs，用于摘要比例检查时的“原文”长度
     * @return HookResult，warnings 为质检不通过时的提示列表
     */
    public HookResult applyPostHooks(Map<String, Object> outputs, Object hooksConfig, Map<String, Object> inputs) {
        if (hooksConfig == null) return HookResult.empty();
        List<?> postList = asList(hooksConfig);
        if (postList.isEmpty()) return HookResult.empty();

        List<String> warnings = new ArrayList<>();
        Map<String, Object> mutable = outputs == null ? new LinkedHashMap<>() : new LinkedHashMap<>(outputs);

        for (Object item : postList) {
            Map<String, Object> hook = asMap(item);
            if (hook == null) continue;
            String type = String.valueOf(hook.get("type"));
            Map<String, Object> params = asMap(hook.get("params"));
            if ("SUMMARY_RATIO_CHECK".equals(type) && params != null) {
                String msg = checkSummaryRatio(mutable, inputs, params);
                if (msg != null) warnings.add(msg);
            }
        }

        if (warnings.isEmpty()) return HookResult.empty();
        HookResult result = HookResult.withWarnings(warnings);
        result.setModifiedOutputs(mutable);
        return result;
    }

    private void injectConstraint(Map<String, Object> inputs, String suffix) {
        String resolved = resolvePlaceholders(suffix, inputs);
        String[] promptKeys = {"query", "prompt", "user_input", "input", "question"};
        for (String key : promptKeys) {
            if (inputs.containsKey(key)) {
                Object v = inputs.get(key);
                if (v instanceof String) {
                    inputs.put(key, ((String) v) + "\n\n" + resolved);
                    log.debug("Pre-Hook INJECT_CONSTRAINT applied to key={}", key);
                    return;
                }
            }
        }
        for (Map.Entry<String, Object> e : inputs.entrySet()) {
            if (e.getValue() instanceof String) {
                inputs.put(e.getKey(), e.getValue() + "\n\n" + resolved);
                log.debug("Pre-Hook INJECT_CONSTRAINT applied to first string key={}", e.getKey());
                return;
            }
        }
        inputs.put("__constraint", resolved);
    }

    private String resolvePlaceholders(String template, Map<String, Object> context) {
        if (template == null || context == null) return template;
        StringBuffer sb = new StringBuffer();
        Matcher m = PLACEHOLDER.matcher(template);
        while (m.find()) {
            String key = m.group(1);
            Object val = context.get(key);
            m.appendReplacement(sb, val != null ? Matcher.quoteReplacement(String.valueOf(val)) : m.group(0));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String checkSummaryRatio(Map<String, Object> outputs, Map<String, Object> inputs, Map<String, Object> params) {
        Number maxRatioNum = (Number) params.get("maxRatio");
        double maxRatio = maxRatioNum != null ? maxRatioNum.doubleValue() : 0.3;
        String warningMessage = (String) params.get("warningMessage");
        if (warningMessage == null) warningMessage = "摘要与原文字数比例超出限制";

        String summaryText = getFirstTextValue(outputs);
        String originalText = inputs != null ? getFirstTextValue(inputs) : null;
        if (summaryText == null || summaryText.isEmpty()) return null;
        int summaryLen = summaryText.length();
        int originalLen = originalText != null ? originalText.length() : 1;
        if (originalLen == 0) originalLen = 1;
        double ratio = (double) summaryLen / originalLen;
        if (ratio > maxRatio) {
            return warningMessage + "（当前比例: " + String.format("%.2f", ratio) + "，限制: " + maxRatio + "）";
        }
        return null;
    }

    private String getFirstTextValue(Map<String, Object> map) {
        if (map == null) return null;
        for (Object v : map.values()) {
            if (v instanceof String) return (String) v;
            if (v instanceof CharSequence) return v.toString();
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private List<?> asList(Object o) {
        if (o instanceof List) return (List<?>) o;
        return Collections.emptyList();
    }

    private Map<String, Object> asMap(Object o) {
        if (o instanceof Map) return (Map<String, Object>) o;
        return null;
    }
}
