package com.dify.infra.app.knowledge;

import com.dify.infra.app.knowledge.dataset.client.DifyAppDatasetClient;
import com.dify.infra.app.knowledge.document.client.DifyAppDocumentClient;
import com.dify.infra.app.knowledge.metadata.client.DifyAppKnowledgeMetadataClient;
import com.dify.infra.app.knowledge.model.client.DifyAppKnowledgeModelClient;
import com.dify.infra.app.knowledge.segment.client.DifyAppSegmentClient;
import org.springframework.stereotype.Component;

/**
 * Dify 知识库 API 统一门面（service-api）。
 * <p>
 * 委托五类 Client：数据集、文档、文档块、模型、元数据和标签。业务可注入本类一次调用各类能力，或直接注入各子 Client。
 * </p>
 *
 * @see DifyAppDatasetClient
 * @see DifyAppDocumentClient
 * @see DifyAppSegmentClient
 * @see DifyAppKnowledgeModelClient
 * @see DifyAppKnowledgeMetadataClient
 */
@Component
public class DifyAppKnowledgeClient {

    private final DifyAppDatasetClient datasetClient;
    private final DifyAppDocumentClient documentClient;
    private final DifyAppSegmentClient segmentClient;
    private final DifyAppKnowledgeModelClient modelClient;
    private final DifyAppKnowledgeMetadataClient metadataClient;

    public DifyAppKnowledgeClient(
            DifyAppDatasetClient datasetClient,
            DifyAppDocumentClient documentClient,
            DifyAppSegmentClient segmentClient,
            DifyAppKnowledgeModelClient modelClient,
            DifyAppKnowledgeMetadataClient metadataClient) {
        this.datasetClient = datasetClient;
        this.documentClient = documentClient;
        this.segmentClient = segmentClient;
        this.modelClient = modelClient;
        this.metadataClient = metadataClient;
    }

    public DifyAppDatasetClient getDatasetClient() {
        return datasetClient;
    }

    public DifyAppDocumentClient getDocumentClient() {
        return documentClient;
    }

    public DifyAppSegmentClient getSegmentClient() {
        return segmentClient;
    }

    public DifyAppKnowledgeModelClient getModelClient() {
        return modelClient;
    }

    public DifyAppKnowledgeMetadataClient getMetadataClient() {
        return metadataClient;
    }
}
