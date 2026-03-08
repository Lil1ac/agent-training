package com.dify.infra.app.common.appinfo.client;

import com.dify.infra.app.common.appinfo.dto.AppInfoResponse;
import com.dify.infra.app.common.appinfo.dto.AppMetaResponse;
import com.dify.infra.app.common.appinfo.dto.AppParametersResponse;
import com.dify.infra.app.common.appinfo.dto.AppSiteResponse;
import com.dify.infra.app.common.appinfo.manager.DifyAppInfoManager;
import org.springframework.stereotype.Component;

/**
 * Dify 发布态应用信息 Client（service-api），Workflow 与 Chatflow 共用。
 *
 * @see com.dify.infra.app.common.appinfo.dto.AppInfoResponse
 * @see com.dify.infra.app.common.appinfo.dto.AppParametersResponse
 * @see com.dify.infra.app.common.appinfo.dto.AppSiteResponse
 */
@Component
public class DifyAppInfoClient {

    private final DifyAppInfoManager infoManager;

    public DifyAppInfoClient(DifyAppInfoManager infoManager) {
        this.infoManager = infoManager;
    }

    public AppInfoResponse getInfoBlocking(String appApiKey) {
        return infoManager.getInfo(appApiKey).block();
    }

    public AppSiteResponse getSiteBlocking(String appApiKey) {
        return infoManager.getSite(appApiKey).block();
    }

    public AppParametersResponse getParametersBlocking(String appApiKey) {
        return infoManager.getParameters(appApiKey).block();
    }

    public AppMetaResponse getMetaBlocking(String appApiKey) {
        return infoManager.getMeta(appApiKey).block();
    }
}
