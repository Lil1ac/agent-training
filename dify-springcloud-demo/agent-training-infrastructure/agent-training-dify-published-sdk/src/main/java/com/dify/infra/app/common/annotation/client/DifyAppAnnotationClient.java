package com.dify.infra.app.common.annotation.client;

import com.dify.infra.app.common.annotation.dto.*;
import com.dify.infra.app.common.annotation.manager.DifyAppAnnotationManager;
import org.springframework.stereotype.Component;

/**
 * Dify 发布态应用标注管理 Client（service-api）。仅暴露阻塞方法。
 */
@Component
public class DifyAppAnnotationClient {

    private final DifyAppAnnotationManager annotationManager;

    public DifyAppAnnotationClient(DifyAppAnnotationManager annotationManager) {
        this.annotationManager = annotationManager;
    }

    public AnnotationListResponse listAnnotationsBlocking(String appApiKey, Integer page, Integer limit) {
        return annotationManager.listAnnotations(appApiKey, page, limit).block();
    }

    public AnnotationItem createAnnotationBlocking(String appApiKey, CreateAnnotationRequest request) {
        return annotationManager.createAnnotation(appApiKey, request).block();
    }

    public AnnotationItem updateAnnotationBlocking(String appApiKey, String annotationId, UpdateAnnotationRequest request) {
        return annotationManager.updateAnnotation(appApiKey, annotationId, request).block();
    }

    public void deleteAnnotationBlocking(String appApiKey, String annotationId) {
        annotationManager.deleteAnnotation(appApiKey, annotationId).block();
    }

    public AsyncJobResponse annotationReplySettingsBlocking(String appApiKey, String action, InitialAnnotationReplySettingsRequest request) {
        return annotationManager.annotationReplySettings(appApiKey, action, request).block();
    }
}
