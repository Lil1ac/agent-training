package com.dify.infra.console.manager;

import com.dify.infra.console.api.DifyAppFeign;
import com.dify.infra.console.support.AuthRefreshedException;
import com.dify.infra.console.support.RetryOnAuthRefresh;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
@RetryOnAuthRefresh
public class DifyAppManager {

    @Autowired
    private DifyAppFeign appFeign;

    @Autowired
    private DifyAuthManager authManager;

    /**
     * 获取Dify应用列表（单页）
     * @param page 页码，从 1 开始
     * @param limit 每页条数
     * @return 响应含 data, total, has_more
     */
    public Map<String, Object> getAppList(int page, int limit) {
        log.debug("获取Dify应用列表 page={}, limit={}", page, limit);
        try {
            return appFeign.getApps(page, limit);
        } catch (AuthRefreshedException e) {
            throw e;
        } catch (Exception e) {
            log.error("获取Dify应用列表失败: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to get Dify apps: " + e.getMessage());
        }
    }

    /**
     * 创建Dify应用
     * @param requestBody 创建应用请求参数
     * @return 创建结果
     */
    public Map<String, Object> createApp(Map<String, Object> requestBody) {
        log.info("创建Dify应用: {}", requestBody);
        try {
            return appFeign.createApp(requestBody);
        } catch (AuthRefreshedException e) {
            throw e;
        } catch (Exception e) {
            log.error("创建Dify应用失败: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to create Dify app: " + e.getMessage());
        }
    }

    /**
     * 创建应用API密钥
     * @param appId 应用ID
     * @param requestBody 创建API密钥请求参数
     * @return 创建结果
     */
    public Map<String, Object> createAppApiKey(String appId, Map<String, Object> requestBody) {
        log.info("为应用 {} 创建API密钥: {}", appId, requestBody);
        try {
            return appFeign.createAppApiKey(appId, requestBody);
        } catch (AuthRefreshedException e) {
            throw e;
        } catch (Exception e) {
            log.error("创建应用API密钥失败: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to create app API key: " + e.getMessage());
        }
    }

    /**
     * 删除Dify应用
     * @param appId 应用ID
     * @return 删除结果
     */
    public Map<String, Object> deleteApp(String appId) {
        log.info("删除Dify应用: {}", appId);
        try {
            return appFeign.deleteApp(appId);
        } catch (AuthRefreshedException e) {
            throw e;
        } catch (Exception e) {
            log.error("删除Dify应用失败: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to delete Dify app: " + e.getMessage());
        }
    }
}

