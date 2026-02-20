package com.agent.training.task.service;

import com.agent.training.task.model.CreateApiKeyRequest;
import com.agent.training.task.model.CreateAppRequest;
import com.agent.training.common.model.PageResult;
import com.agent.training.task.model.TestConnectionRequest;
import com.dify.infra.console.model.DifyApiKey;
import com.dify.infra.console.model.DifyApp;

import java.util.List;
import java.util.Map;

public interface DifyAppService {
    List<DifyApp> getAppList();
    PageResult<DifyApp> getAppPage(int page, int pageSize, String keyword);
    DifyApp createApp(CreateAppRequest request);
    DifyApiKey createApiKey(CreateApiKeyRequest request);
    void deleteApp(String appId);
    Map<String, Object> testConnection(TestConnectionRequest request);
}

