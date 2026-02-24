package com.dify.infra.app.workflow.files.manager;

import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import com.dify.infra.app.workflow.files.dto.UploadFileResponse;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.core.io.Resource;
import reactor.core.publisher.Mono;

/**
 * Dify 发布态应用文件 API（service-api）。
 */
@Component
public class DifyAppFilesManager extends DifyAppApiSupport {

    public DifyAppFilesManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    public Mono<UploadFileResponse> uploadFile(String appApiKey, Resource fileResource, String user) {
        String path = "/files/upload";

        MultipartBodyBuilder bodyBuilder = new MultipartBodyBuilder();
        bodyBuilder.part("file", fileResource);
        bodyBuilder.part("user", user);

        return webClient.post()
                .uri(path)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .accept(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + appApiKey)
                .body(BodyInserters.fromMultipartData(bodyBuilder.build()))
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(UploadFileResponse.class);
    }
}
