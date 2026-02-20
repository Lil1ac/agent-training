package com.agent.training.task.service.impl;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.DifyException;
import com.agent.training.common.model.PageResult;
import com.agent.training.task.model.CreateApiKeyRequest;
import com.agent.training.task.model.CreateAppRequest;
import com.agent.training.task.model.TestConnectionRequest;
import com.agent.training.task.service.DifyAppService;
import com.dify.infra.console.client.DifyAppClient;
import com.dify.infra.console.model.DifyApiKey;
import com.dify.infra.console.model.DifyApp;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class DifyAppServiceImpl implements DifyAppService {

    @Autowired
    private DifyAppClient difyAppClient;

    @Override
    public List<DifyApp> getAppList() {
        try {
            log.info("调用 DifyClient 获取应用列表");
            return difyAppClient.getAppList();
        } catch (Exception e) {
            log.error("获取 Dify 应用列表失败", e);
            throw new DifyException("api_call_failed", "获取 Dify 应用列表失败: " + e.getMessage());
        }
    }

    @Override
    public PageResult<DifyApp> getAppPage(int page, int pageSize, String keyword) {
        int safePage = Math.max(1, page);
        int safePageSize = Math.max(1, Math.min(pageSize, 100));

        List<DifyApp> all = getAppList();
        List<DifyApp> filtered;
        if (keyword == null || keyword.trim().isEmpty()) {
            filtered = all;
        } else {
            String q = keyword.trim().toLowerCase();
            filtered = all.stream()
                    .filter(a -> {
                        String name = a.getName() == null ? "" : a.getName().toLowerCase();
                        String id = a.getId() == null ? "" : a.getId().toLowerCase();
                        return name.contains(q) || id.contains(q);
                    })
                    .collect(Collectors.toList());
        }

        long total = filtered.size();
        int start = (safePage - 1) * safePageSize;
        if (start >= filtered.size()) {
            return new PageResult<>(List.of(), total, safePage, safePageSize);
        }
        int end = Math.min(start + safePageSize, filtered.size());
        List<DifyApp> items = filtered.subList(start, end);
        return new PageResult<>(items, total, safePage, safePageSize);
    }

    @Override
    public DifyApp createApp(CreateAppRequest request) {
        String appName = request.getAppName() != null ? request.getAppName() : request.getName();
        String appMode = request.getAppMode();
        String mode = request.getMode();
        
        if (appName == null || appName.trim().isEmpty()) {
            throw new BusinessException("bad_request", "应用名称不能为空");
        }

        DifyApp app = new DifyApp();
        app.setName(appName);
        if (appMode != null && !appMode.isEmpty()) {
            app.setMode(appMode);
        } else if (mode != null && !mode.isEmpty()) {
            app.setMode(mode);
        }
        
        try {
            log.info("调用 DifyClient 创建应用: {}", appName);
            return difyAppClient.createApp(app);
        } catch (Exception e) {
            log.error("创建 Dify 应用失败", e);
            throw new DifyException("api_call_failed", "创建 Dify 应用失败: " + e.getMessage());
        }
    }

    @Override
    public DifyApiKey createApiKey(CreateApiKeyRequest request) {
        String appId = request.getAppId();
        if (appId == null || appId.trim().isEmpty()) {
            throw new BusinessException("bad_request", "appId 不能为空");
        }

        Map<String, Object> body = new HashMap<>();
        if (request.getName() != null) {
            body.put("name", request.getName());
        }

        try {
            log.info("调用 DifyClient 生成 API Key: appId={}", appId);
            return difyAppClient.createAppApiKey(appId, body);
        } catch (Exception e) {
            log.error("生成 API Key 失败", e);
            throw new DifyException("api_call_failed", "生成 API Key 失败: " + e.getMessage());
        }
    }

    @Override
    public void deleteApp(String appId) {
        if (appId == null || appId.trim().isEmpty()) {
            throw new BusinessException("bad_request", "appId 不能为空");
        }
        try {
            log.info("调用 DifyClient 删除应用: appId={}", appId);
            difyAppClient.deleteApp(appId);
        } catch (Exception e) {
            log.error("删除 Dify 应用失败", e);
            throw new DifyException("api_call_failed", "删除 Dify 应用失败: " + e.getMessage());
        }
    }

    @Override
    public Map<String, Object> testConnection(TestConnectionRequest request) {
        // 使用配置的凭证测试连接（忽略请求参数，除非需要动态重配置，这在 Feign 中较复杂）；
        // 我们只需尝试获取应用列表来验证后端与 Dify 的连接。
        try {
            log.info("测试 Dify 连接");
            difyAppClient.getAppList();
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            return result;
        } catch (Exception e) {
            log.error("Dify 连接测试失败", e);
            Map<String, Object> result = new HashMap<>();
            result.put("success", false);
            result.put("message", "连接失败: " + e.getMessage());
            return result;
        }
    }
}
