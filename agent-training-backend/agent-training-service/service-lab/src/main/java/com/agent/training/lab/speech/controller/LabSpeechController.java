package com.agent.training.lab.speech.controller;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.speech.service.LabSpeechService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * 实验台统一语音接口（标准演练与自由实验共用）：Dify Console API + Pool App。
 */
@RestController
@RequestMapping("/api/lab/speech")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "语音服务", description = "语音转文字与文字转语音")
public class LabSpeechController {

    private final LabSpeechService labSpeechService;

    /** 带文件名的字节资源，供 multipart 上传（避免匿名类触发部分 IDE 语法误报） */
    private static final class NamedByteArrayResource extends ByteArrayResource {
        private final String filename;

        NamedByteArrayResource(byte[] byteArray, String filename) {
            super(byteArray);
            this.filename = filename;
        }

        @Override
        public String getFilename() {
            return filename;
        }
    }

    @Operation(summary = "文字转语音")
    @PostMapping("/text-to-audio")
    public ResponseEntity<byte[]> textToAudio(@RequestBody TextToAudioBody body) {
        if (body == null || body.getUserId() == null) {
            return ResponseEntity.badRequest().build();
        }
        byte[] audio = labSpeechService.textToAudio(body.getUserId(), body.getText() != null ? body.getText() : "");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_OCTET_STREAM_VALUE)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(audio);
    }

    @Operation(summary = "语音转文字")
    @PostMapping(value = "/audio-to-text", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AudioToTextResponse audioToText(
            @RequestParam("userId") UUID userId,
            @RequestPart("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("bad_request", "file 不能为空");
        }
        try {
            String orig = file.getOriginalFilename();
            String filename = orig != null ? orig : "recording.webm";
            log.info("audio-to-text 收到文件: originalFilename={}, contentType={}, size={}bytes",
                    orig, file.getContentType(), file.getSize());
            NamedByteArrayResource resource = new NamedByteArrayResource(file.getBytes(), filename);
            String text = labSpeechService.audioToText(userId, resource, file.getContentType());
            AudioToTextResponse r = new AudioToTextResponse();
            r.setText(text != null ? text : "");
            return r;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("audio-to-text 处理失败", e);
            throw new BusinessException("speech_stt_failed", e.getMessage() != null ? e.getMessage() : "语音转文字失败");
        }
    }

    @Data
    public static class TextToAudioBody {
        private UUID userId;
        private String text;
    }

    @Data
    public static class AudioToTextResponse {
        private String text;
    }
}
