package com.dify.infra.app.common.files.manager;

import com.dify.infra.app.common.files.dto.UploadFileResponse;
import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import reactor.core.publisher.Mono;

/**
 * Dify 发布态应用文件 API（service-api），Workflow 与 Chatflow 共用。
 */
@Component
public class DifyAppFilesManager extends DifyAppApiSupport {

    public DifyAppFilesManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    /**
     * 文件预览或下载。对应 API：GET /v1/files/{file_id}/preview。
     *
     * @param appApiKey    发布态应用 API Key
     * @param fileId       文件 ID（上传接口返回的 id）
     * @param asAttachment 是否作为附件下载（true 时响应头 Content-Disposition 为 attachment）
     * @return 文件二进制内容
     */
    public Mono<byte[]> previewFile(String appApiKey, String fileId, boolean asAttachment) {
        String path = "/files/" + fileId + "/preview";
        return webClient.get()
                .uri(uriBuilder -> uriBuilder.path(path).queryParam("as_attachment", asAttachment).build())
                .accept(MediaType.APPLICATION_OCTET_STREAM)
                .header("Authorization", "Bearer " + appApiKey)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(byte[].class);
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
