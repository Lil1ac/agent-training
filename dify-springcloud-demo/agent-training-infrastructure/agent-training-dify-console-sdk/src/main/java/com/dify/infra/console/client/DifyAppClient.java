package com.dify.infra.console.client;

import com.dify.infra.console.model.DifyApiKey;
import com.dify.infra.console.model.DifyApp;
import com.dify.infra.console.manager.DifyAppManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Component
public class DifyAppClient {

    @Autowired
    private DifyAppManager appManager;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 获取应用列表
     * @return 应用列表
     */
    public List<DifyApp> getAppList() {
        Map<String, Object> result = appManager.getAppList();
        if (result != null && result.containsKey("data")) {
            List<Map<String, Object>> data = (List<Map<String, Object>>) result.get("data");
            return data.stream()
                    .map(map -> objectMapper.convertValue(map, DifyApp.class))
                    .collect(Collectors.toList());
        }
        return Collections.emptyList();
    }

    /**
     * 创建应用
     * @param app 应用模型 (只需填充name, mode等必要字段)
     * @return 创建后的应用
     */
    public DifyApp createApp(DifyApp app) {
        Map<String, Object> requestBody = objectMapper.convertValue(app, Map.class);
        Map<String, Object> result = appManager.createApp(requestBody);
        return objectMapper.convertValue(result, DifyApp.class);
    }
    
    /**
     * 创建应用API密钥
     * @param appId 应用ID
     * @param body 请求体 (可选，包含name等)
     * @return 密钥信息
     */
    public DifyApiKey createAppApiKey(String appId, Map<String, Object> body) {
        Map<String, Object> result = appManager.createAppApiKey(appId, body != null ? body : Collections.emptyMap());
        return objectMapper.convertValue(result, DifyApiKey.class);
    }

    /**
     * 删除应用
     * @param appId 应用ID
     */
    public void deleteApp(String appId) {
        appManager.deleteApp(appId);
    }
}

