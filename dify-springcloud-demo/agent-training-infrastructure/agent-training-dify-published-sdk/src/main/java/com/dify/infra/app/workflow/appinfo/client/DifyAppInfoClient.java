package com.dify.infra.app.workflow.appinfo.client;

import com.dify.infra.app.workflow.appinfo.dto.AppInfoResponse;
import com.dify.infra.app.workflow.appinfo.dto.AppParametersResponse;
import com.dify.infra.app.workflow.appinfo.dto.AppSiteResponse;
import com.dify.infra.app.workflow.appinfo.manager.DifyAppInfoManager;
import org.springframework.stereotype.Component;

/**
 * Dify 发布态应用信息 Client（service-api）。
 * <p>
 * 提供应用基本信息、站点配置、输入参数/文件上传配置的查询，鉴权方式为 Bearer APP_API_KEY。
 * </p>
 *
 * @see com.dify.infra.app.workflow.appinfo.dto.AppInfoResponse
 * @see com.dify.infra.app.workflow.appinfo.dto.AppParametersResponse
 * @see com.dify.infra.app.workflow.appinfo.dto.AppSiteResponse
 */
@Component
public class DifyAppInfoClient {

    private final DifyAppInfoManager infoManager;

    public DifyAppInfoClient(DifyAppInfoManager infoManager) {
        this.infoManager = infoManager;
    }

    /**
     * 获取应用基本信息（阻塞）。
     * 对应 API：GET /v1/info。
     *
     * @param appApiKey 发布态应用 API Key
     * @return name、description、tags、mode、author_name
     */
    public AppInfoResponse getInfoBlocking(String appApiKey) {
        return infoManager.getInfo(appApiKey).block();
    }

    /**
     * 获取应用 WebApp 站点配置（阻塞）。
     * 对应 API：GET /v1/site。
     *
     * @param appApiKey 发布态应用 API Key
     * @return title、icon、description、copyright、custom_disclaimer、default_language 等
     */
    public AppSiteResponse getSiteBlocking(String appApiKey) {
        return infoManager.getSite(appApiKey).block();
    }

    /**
     * 获取应用参数配置（阻塞）。
     * 对应 API：GET /v1/parameters。用于渲染输入表单、文件上传限制等。
     *
     * @param appApiKey 发布态应用 API Key
     * @return user_input_form（输入项）、file_upload（文档/图片等限制）、system_parameters（大小限制等）
     */
    public AppParametersResponse getParametersBlocking(String appApiKey) {
        return infoManager.getParameters(appApiKey).block();
    }
}
