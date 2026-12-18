package com.agent.training.resource.nativeflow;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 区分校方与自定义端点。配置对象只在资源服务内使用，避免把密钥带进绑定、异常或 toString。 */
@Component
final class ModelEndpoint {
    private static final int CAMPUS_BATCH_LIMIT = 8192;
    private static final Set<String> CAMPUS_PARAMETERS = Set.of("temperature", "top_p", "max_tokens");
    final String base;
    final String name;
    final String token;
    final String embedding;
    final long revision;
    final boolean ecnu;

    ModelEndpoint(@Value("${workflow.model.url:}") String base,
                  @Value("${workflow.model.name:}") String name,
                  @Value("${workflow.model.token:}") String token,
                  @Value("${workflow.model.embedding:}") String embedding,
                  @Value("${workflow.model.revision:1}") long revision,
                  @Value("${workflow.model.ecnu-api-key:}") String key,
                  @Value("${workflow.model.ecnu-chat-model:}") String campusModel) {
        this.revision = revision;
        this.ecnu = !key.isBlank();
        if (ecnu) {
            // 校方令牌只能绑定校方固定地址。两个来源同时存在时要求部署者明确选择。
            if (!base.isBlank() || !name.isBlank() || !token.isBlank() || !embedding.isBlank()) {
                throw new IllegalArgumentException("华东师大与自定义模型配置不能混用，请只启用一组");
            }
            if (key.length() > 4096 || key.chars().anyMatch(ch -> ch < 33 || ch > 126)) {
                throw new IllegalArgumentException("请检查华东师大模型令牌格式");
            }
            this.name = campusModel.isBlank() ? "ecnu-plus" : campusModel;
            if (!Set.of("ecnu-plus", "ecnu-max").contains(this.name)) {
                throw new IllegalArgumentException("ECNU_CHAT_MODEL 仅支持 ecnu-plus 和 ecnu-max");
            }
            this.base = "https://chat.ecnu.edu.cn/open/api/v1";
            this.token = key;
            this.embedding = "ecnu-embedding-small";
        } else {
            this.name = name;
            this.base = base;
            this.token = token;
            this.embedding = embedding;
        }
    }

    int chatLimit() {
        if (!ecnu) return 8;
        return name.equals("ecnu-plus") ? 5 : 3;
    }

    void validate(Map<String, Number> parameters) {
        if (!ecnu) return;
        // 公共 DSL 允许其他端点的采样参数。校方只开放通用采样项并保留平台的输出预算。
        for (String key : parameters.keySet()) {
            if (!CAMPUS_PARAMETERS.contains(key)) {
                throw new IllegalArgumentException("华东师大模型未启用参数 " + key + "，请重新选择模型或调整参数");
            }
        }
        if (parameters.getOrDefault("temperature", 0).doubleValue() > 1) {
            throw new IllegalArgumentException("华东师大模型的温度范围为 0 到 1");
        }
    }

    boolean acceptsDimension(int size) {
        return ecnu ? size == 1024 : size >= 1 && size <= 4096;
    }

    /** 每条分段已限制在 4000 字符以内，按批次总长度再切分，不改变分段编号。 */
    List<List<String>> batches(List<String> texts) {
        if (!ecnu) return List.of(texts);
        var batches = new ArrayList<List<String>>();
        int start = 0, chars = 0;
        for (int i = 0; i < texts.size(); i++) {
            int length = texts.get(i).length();
            if (chars + length > CAMPUS_BATCH_LIMIT) {
                batches.add(texts.subList(start, i));
                chars = 0;
                start = i;
            }
            chars += length;
        }
        batches.add(texts.subList(start, texts.size()));
        return batches;
    }
}
