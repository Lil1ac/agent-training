package com.dify.infra.app.chat.speech.client;

import com.dify.infra.app.chat.speech.dto.AudioToTextResponse;
import com.dify.infra.app.chat.speech.dto.TextToAudioRequest;
import com.dify.infra.app.chat.speech.manager.DifyChatSpeechManager;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Dify 聊天工作流语音与文字转换 Client（service-api）。仅暴露阻塞方法。
 */
@Component
public class DifyChatSpeechClient {

    private final DifyChatSpeechManager speechManager;

    public DifyChatSpeechClient(DifyChatSpeechManager speechManager) {
        this.speechManager = speechManager;
    }

    public AudioToTextResponse audioToTextBlocking(String appApiKey, Resource fileResource, String user) {
        return speechManager.audioToText(appApiKey, fileResource, user).block();
    }

    public byte[] textToAudioBlocking(String appApiKey, TextToAudioRequest request) {
        return speechManager.textToAudio(appApiKey, request).block();
    }
}
