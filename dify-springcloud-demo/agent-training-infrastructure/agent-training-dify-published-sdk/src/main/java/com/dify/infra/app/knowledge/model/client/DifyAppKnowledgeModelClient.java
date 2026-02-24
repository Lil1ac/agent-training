package com.dify.infra.app.knowledge.model.client;

import com.dify.infra.app.knowledge.model.dto.EmbeddingModelsResponse;
import com.dify.infra.app.knowledge.model.manager.DifyAppKnowledgeModelManager;
import org.springframework.stereotype.Component;

/**
 * Dify 知识库模型 Client（service-api）。
 * <p>
 * 仅提供阻塞方法；需响应式时请直接注入 {@link DifyAppKnowledgeModelManager}。
 * </p>
 *
 * @see DifyAppKnowledgeModelManager
 */
@Component
public class DifyAppKnowledgeModelClient {

    private final DifyAppKnowledgeModelManager modelManager;

    public DifyAppKnowledgeModelClient(DifyAppKnowledgeModelManager modelManager) {
        this.modelManager = modelManager;
    }

    /** 获取可用的嵌入模型列表。对应 API：GET /v1/workspaces/current/models/model-types/text-embedding。 */
    public EmbeddingModelsResponse getEmbeddingModelsBlocking(String apiKey) {
        return modelManager.getEmbeddingModels(apiKey).block();
    }
}
