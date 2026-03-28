package com.agent.training.lab.speech.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.exception.PoolErrorCodes;
import com.agent.training.lab.pool.entity.WorkflowAppPool;
import com.agent.training.lab.pool.service.WorkflowAppPoolService;
import com.dify.infra.console.manager.DifyConsoleSpeechManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * 聊天工作流语音：分配 Pool 中的 advanced-chat App，调用 Dify Console TTS/STT，用毕释放。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LabSpeechService {

    private final WorkflowAppPoolService workflowAppPoolService;
    private final DifyConsoleSpeechManager difyConsoleSpeechManager;

    public byte[] textToAudio(UUID userId, String text) {
        if (userId == null) {
            throw new BusinessException("bad_request", "userId 不能为空");
        }
        if (text == null || text.isBlank()) {
            throw new BusinessException("bad_request", "text 不能为空");
        }
        String appId;
        try {
            appId = workflowAppPoolService.allocate(userId, WorkflowAppPool.APP_MODE_ADVANCED_CHAT);
        } catch (BusinessException e) {
            if (PoolErrorCodes.WORKFLOW_POOL_EXHAUSTED.equals(e.getErrorCode())
                    || PoolErrorCodes.APP_POOL_QUEUED.equals(e.getErrorCode())) {
                throw new BusinessException(PoolErrorCodes.APP_POOL_UNAVAILABLE, "暂无可用执行环境，请稍后重试");
            }
            throw e;
        }
        try {
            log.info("text-to-audio 使用池应用 appId={} userId={}", appId, userId);
            return difyConsoleSpeechManager.textToAudioBlocking(appId, text);
        } catch (Exception e) {
            log.error("Console text-to-audio 失败 appId={} userId={}", appId, userId, e);
            throw new BusinessException("speech_tts_failed", e.getMessage() != null ? e.getMessage() : "文字转语音失败");
        } finally {
            workflowAppPoolService.release(appId, userId);
        }
    }

    public String audioToText(UUID userId, Resource file, String contentType) {
        if (userId == null) {
            throw new BusinessException("bad_request", "userId 不能为空");
        }
        if (file == null) {
            throw new BusinessException("bad_request", "file 不能为空");
        }
        String appId;
        try {
            appId = workflowAppPoolService.allocate(userId, WorkflowAppPool.APP_MODE_ADVANCED_CHAT);
        } catch (BusinessException e) {
            if (PoolErrorCodes.WORKFLOW_POOL_EXHAUSTED.equals(e.getErrorCode())
                    || PoolErrorCodes.APP_POOL_QUEUED.equals(e.getErrorCode())) {
                throw new BusinessException(PoolErrorCodes.APP_POOL_UNAVAILABLE, "暂无可用执行环境，请稍后重试");
            }
            throw e;
        }
        try {
            log.info("audio-to-text 使用池应用 appId={} userId={}", appId, userId);
            return difyConsoleSpeechManager.audioToTextBlocking(appId, file, contentType, userId.toString());
        } catch (Exception e) {
            log.error("Console audio-to-text 失败 appId={} userId={}", appId, userId, e);
            throw new BusinessException("speech_stt_failed", e.getMessage() != null ? e.getMessage() : "语音转文字失败");
        } finally {
            workflowAppPoolService.release(appId, userId);
        }
    }
}
