package com.dify.infra.app.common.appinfo.manager;

import com.dify.infra.app.common.appinfo.dto.AppInfoResponse;
import com.dify.infra.app.common.appinfo.dto.AppMetaResponse;
import com.dify.infra.app.common.appinfo.dto.AppParametersResponse;
import com.dify.infra.app.common.appinfo.dto.AppSiteResponse;
import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Dify 发布态应用信息 API（service-api），Workflow 与 Chatflow 共用。
 */
@Component
public class DifyAppInfoManager extends DifyAppApiSupport {

    public DifyAppInfoManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    public Mono<AppInfoResponse> getInfo(String appApiKey) {
        String path = "/info";
        return webClient.get()
                .uri(path)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(AppInfoResponse.class);
    }

    public Mono<AppSiteResponse> getSite(String appApiKey) {
        String path = "/site";
        return webClient.get()
                .uri(path)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(AppSiteResponse.class);
    }

    public Mono<AppParametersResponse> getParameters(String appApiKey) {
        String path = "/parameters";
        return webClient.get()
                .uri(path)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(AppParametersResponse.class);
    }

    public Mono<AppMetaResponse> getMeta(String appApiKey) {
        String path = "/meta";
        return webClient.get()
                .uri(path)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(AppMetaResponse.class);
    }
}
