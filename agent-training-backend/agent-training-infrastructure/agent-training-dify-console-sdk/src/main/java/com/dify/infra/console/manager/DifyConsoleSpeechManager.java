package com.dify.infra.console.manager;

import com.dify.infra.console.config.DifyAuthExchangeFilterFunction;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.netty.channel.ChannelOption;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Dify Console 应用内语音接口：文本转语音、语音转文本。
 * 路径与 Dify 控制台一致：/console/api/apps/{appId}/text-to-audio、/audio-to-text。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DifyConsoleSpeechManager {

    private final DifyAuthExchangeFilterFunction authFilter;

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Value("${dify.api.base-url}")
    private String difyApiUrl;

    private WebClient webClient;

    @PostConstruct
    public void init() {
        ConnectionProvider provider = ConnectionProvider.builder("dify-speech-pool")
                .maxConnections(50)
                .pendingAcquireMaxCount(50)
                .pendingAcquireTimeout(Duration.ofSeconds(30))
                .maxIdleTime(Duration.ofSeconds(300))
                .maxLifeTime(Duration.ofSeconds(600))
                .build();
        HttpClient httpClient = HttpClient.create(provider)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 10000)
                .responseTimeout(Duration.ofSeconds(120));
        this.webClient = WebClient.builder()
                .baseUrl(difyApiUrl)
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .filter(authFilter)
                .build();
    }

    /**
     * POST /console/api/apps/{appId}/text-to-audio
     */
    public byte[] textToAudioBlocking(String appId, String text) {
        String path = "/console/api/apps/" + appId + "/text-to-audio";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("text", text);
        body.put("voice", "default");
        body.put("language", "zh-Hans");
        body.put("streaming", false);

        byte[] bytes = webClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_OCTET_STREAM, MediaType.APPLICATION_JSON, MediaType.ALL)
                .bodyValue(body)
                .retrieve()
                .onStatus(status -> status.isError(), response ->
                        response.bodyToMono(String.class).defaultIfEmpty("").flatMap(msg -> {
                            log.error("Console text-to-audio 失败: status={}, body={}", response.statusCode(), truncate(msg));
                            return Mono.error(new RuntimeException("Console text-to-audio 失败: HTTP " + response.statusCode().value()));
                        }))
                .bodyToMono(byte[].class)
                .block();
        return bytes != null ? bytes : new byte[0];
    }

    /**
     * POST /console/api/apps/{appId}/audio-to-text（multipart）
     *
     * @param contentType 原始文件 Content-Type（如 audio/webm），用于显式设置 multipart part 的媒体类型；
     *                    为 null 时按文件扩展名推断。
     */
    public String audioToTextBlocking(String appId, Resource fileResource, String contentType, String user) {
        String path = "/console/api/apps/" + appId + "/audio-to-text";

        String filename = fileResource.getFilename();
        if (filename == null || filename.isBlank()) {
            filename = "recording.webm";
        }
        MediaType partMediaType = resolveAudioMediaType(contentType, filename);

        byte[] fileBytes;
        try {
            fileBytes = fileResource.getInputStream().readAllBytes();
        } catch (IOException e) {
            throw new RuntimeException("读取音频文件失败", e);
        }

        log.info("audio-to-text 准备发送: appId={}, filename={}, incomingContentType={}, resolvedMediaType={}, size={}bytes",
                appId, filename, contentType, partMediaType, fileBytes.length);

        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentDispositionFormData("file", filename);
        partHeaders.setContentType(partMediaType);
        builder.part("file", new HttpEntity<>(fileBytes, partHeaders));
        builder.part("user", user != null ? user : "");

        String json = webClient.post()
                .uri(path)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .accept(MediaType.APPLICATION_JSON)
                .body(BodyInserters.fromMultipartData(builder.build()))
                .retrieve()
                .onStatus(status -> status.isError(), response ->
                        response.bodyToMono(String.class).defaultIfEmpty("").flatMap(body ->
                                Mono.error(audioToTextError(appId, response.statusCode(), body))))
                .bodyToMono(String.class)
                .block();

        if (json == null || json.isBlank()) {
            return "";
        }
        try {
            JsonNode root = OBJECT_MAPPER.readTree(json);
            if (root.has("text")) {
                return root.path("text").asText("");
            }
            return json;
        } catch (Exception e) {
            log.warn("解析 audio-to-text 响应失败: {}", e.getMessage());
            return json;
        }
    }

    private static RuntimeException audioToTextError(String appId, HttpStatusCode status, String body) {
        log.error("Console audio-to-text 失败: appId={}, status={}, body={}", appId, status, truncate(body));
        String difyMsg = extractDifyErrorMessage(body);
        if (difyMsg != null && difyMsg.contains("Speech to text is not enabled")) {
            return new RuntimeException(
                    "语音转文字未启用（appId=" + appId + "）：请在 Dify 控制台为该应用开启 Speech to text，并在工作空间配置可用的 STT 模型。");
        }
        if (difyMsg != null && !difyMsg.isBlank()) {
            return new RuntimeException("Console audio-to-text 失败（appId=" + appId + "）: " + difyMsg);
        }
        return new RuntimeException("Console audio-to-text 失败（appId=" + appId + "）: HTTP " + status.value());
    }

    private static String extractDifyErrorMessage(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode root = OBJECT_MAPPER.readTree(json);
            if (root.hasNonNull("message")) {
                return root.path("message").asText();
            }
        } catch (Exception ignored) {
            // 非 JSON 时返回原文便于排查
        }
        return json.trim();
    }

    /**
     * 解析音频 Content-Type：优先使用调用方提供的原始类型，兜底按文件扩展名映射为 audio/* 类型。
     * 避免 Spring 默认把 .webm 映射为 video/webm 导致 Dify 415。
     */
    private static MediaType resolveAudioMediaType(String contentType, String filename) {
        if (contentType != null && !contentType.isBlank()) {
            try {
                MediaType parsed = MediaType.parseMediaType(contentType);
                return new MediaType(parsed.getType(), parsed.getSubtype());
            } catch (Exception ignored) {
            }
        }
        if (filename != null) {
            String lower = filename.toLowerCase();
            if (lower.endsWith(".webm")) return MediaType.parseMediaType("audio/webm");
            if (lower.endsWith(".mp3"))  return MediaType.parseMediaType("audio/mpeg");
            if (lower.endsWith(".wav"))  return MediaType.parseMediaType("audio/wav");
            if (lower.endsWith(".m4a"))  return MediaType.parseMediaType("audio/mp4");
            if (lower.endsWith(".mp4"))  return MediaType.parseMediaType("audio/mp4");
            if (lower.endsWith(".ogg"))  return MediaType.parseMediaType("audio/ogg");
            if (lower.endsWith(".flac")) return MediaType.parseMediaType("audio/flac");
            if (lower.endsWith(".amr"))  return MediaType.parseMediaType("audio/amr");
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }

    private static String truncate(String s) {
        if (s == null || s.length() <= 2000) return s;
        return s.substring(0, 2000) + "...(truncated)";
    }
}
