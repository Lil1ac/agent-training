package com.agent.training.lab.speech.controller;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.runtime.GraphSnapshotRunClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/** 标准演练与自由实验共用 Dify 执行工作区的语音模型。 */
@RestController
@RequestMapping("/api/lab/speech")
@RequiredArgsConstructor
@Tag(name = "语音服务", description = "语音转文字与文字转语音")
public class LabSpeechController {
    private final GraphSnapshotRunClient runtime;

    @Operation(summary = "文字转语音")
    @PostMapping("/text-to-audio")
    public ResponseEntity<byte[]> textToAudio(@RequestHeader("X-User-Id") UUID userId,
                                              @RequestBody TextToAudioBody body) {
        if (body.text() == null || body.text().isBlank()) {
            throw new BusinessException("bad_request", "text 不能为空");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(runtime.textToAudio(userId, body.text()));
    }

    @Operation(summary = "语音转文字")
    @PostMapping(value = "/audio-to-text", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AudioToTextResponse audioToText(@RequestHeader("X-User-Id") UUID userId,
                                           @RequestPart("file") MultipartFile file) {
        if (file.isEmpty()) {
            throw new BusinessException("bad_request", "file 不能为空");
        }
        String text = runtime.audioToText(userId, file.getResource(), file.getContentType());
        return new AudioToTextResponse(text == null ? "" : text);
    }

    public record TextToAudioBody(String text) {}

    public record AudioToTextResponse(String text) {}
}
