package com.dify.infra.app.knowledge.metadata.client;

import com.dify.infra.app.knowledge.metadata.dto.CreateTagRequest;
import com.dify.infra.app.knowledge.metadata.dto.DatasetTag;
import com.dify.infra.app.knowledge.metadata.dto.DeleteTagRequest;
import com.dify.infra.app.knowledge.metadata.manager.DifyAppKnowledgeMetadataManager;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Dify 知识库元数据和标签 Client（service-api）。
 * <p>
 * 仅提供阻塞方法；需响应式时请直接注入 {@link DifyAppKnowledgeMetadataManager}。
 * </p>
 *
 * @see DifyAppKnowledgeMetadataManager
 */
@Component
public class DifyAppKnowledgeMetadataClient {

    private final DifyAppKnowledgeMetadataManager metadataManager;

    public DifyAppKnowledgeMetadataClient(DifyAppKnowledgeMetadataManager metadataManager) {
        this.metadataManager = metadataManager;
    }

    /** 获取知识库类型标签列表。对应 API：GET /v1/datasets/tags。 */
    public List<DatasetTag> listTagsBlocking(String apiKey) {
        return metadataManager.listTags(apiKey).block();
    }

    /** 创建知识库类型标签。对应 API：POST /v1/datasets/tags。 */
    public DatasetTag createTagBlocking(String apiKey, CreateTagRequest request) {
        return metadataManager.createTag(apiKey, request).block();
    }

    /** 删除知识库类型标签。对应 API：DELETE /v1/datasets/tags。 */
    public void deleteTagBlocking(String apiKey, DeleteTagRequest request) {
        metadataManager.deleteTag(apiKey, request).block();
    }
}
