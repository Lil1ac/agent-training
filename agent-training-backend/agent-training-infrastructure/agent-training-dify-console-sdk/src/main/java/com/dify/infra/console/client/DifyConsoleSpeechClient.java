package com.dify.infra.console.client;

import com.dify.infra.console.manager.DifyConsoleSpeechManager;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DifyConsoleSpeechClient {

    private final DifyConsoleSpeechManager speechManager;

    public byte[] textToAudioBlocking(String appId, String text) {
        return speechManager.textToAudioBlocking(appId, text);
    }

    public String audioToTextBlocking(String appId, Resource fileResource, String contentType, String user) {
        return speechManager.audioToTextBlocking(appId, fileResource, contentType, user);
    }
}
