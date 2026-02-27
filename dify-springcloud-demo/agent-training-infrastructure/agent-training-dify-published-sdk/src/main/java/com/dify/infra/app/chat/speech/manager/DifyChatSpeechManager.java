package com.dify.infra.app.chat.speech.manager;

import com.dify.infra.app.chat.speech.dto.AudioToTextResponse;
import com.dify.infra.app.chat.speech.dto.TextToAudioRequest;
import com.dify.infra.app.core.DifyAppApiSupport;
import com.dify.infra.app.core.DifyAppWebClientProvider;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import reactor.core.publisher.Mono;

/**
 * Dify 聊天工作流语音与文字转换 API（service-api）。
 */
@Component
public class DifyChatSpeechManager extends DifyAppApiSupport {

    public DifyChatSpeechManager(DifyAppWebClientProvider webClientProvider) {
        super(webClientProvider.getWebClient());
    }

    /**
     * 语音转文字。对应 API：POST /audio-to-text，multipart file + user。
     */
    public Mono<AudioToTextResponse> audioToText(String appApiKey, Resource fileResource, String user) {
        String path = "/audio-to-text";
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
                .bodyToMono(AudioToTextResponse.class);
    }

    /**
     * 文字转语音。对应 API：POST /text-to-audio，响应为 binary（audio/wav 或 audio/mp3）。
     */
    public Mono<byte[]> textToAudio(String appApiKey, TextToAudioRequest request) {
        String path = "/text-to-audio";
        return webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_OCTET_STREAM)
                .header("Authorization", "Bearer " + appApiKey)
                .bodyValue(request)
                .retrieve()
                .onStatus(status -> status.isError(), response -> toApiException(path, response.statusCode(), response.bodyToMono(String.class)))
                .bodyToMono(byte[].class);
    }
}
