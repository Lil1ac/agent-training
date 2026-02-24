package com.dify.infra.app.knowledge.segment.client;

import com.dify.infra.app.knowledge.segment.dto.*;
import com.dify.infra.app.knowledge.segment.manager.DifyAppSegmentManager;
import org.springframework.stereotype.Component;

/**
 * Dify 知识库文档块（段落/子块）Client（service-api）。
 * <p>
 * 仅提供阻塞方法；需响应式时请直接注入 {@link DifyAppSegmentManager}。
 * </p>
 *
 * @see DifyAppSegmentManager
 */
@Component
public class DifyAppSegmentClient {

    private final DifyAppSegmentManager segmentManager;

    public DifyAppSegmentClient(DifyAppSegmentManager segmentManager) {
        this.segmentManager = segmentManager;
    }

    public SegmentListResponse listSegmentsBlocking(String apiKey, String datasetId, String documentId, SegmentListQuery query) {
        return segmentManager.listSegments(apiKey, datasetId, documentId, query).block();
    }

    public SegmentListResponse createSegmentsBlocking(String apiKey, String datasetId, String documentId, CreateSegmentsRequest request) {
        return segmentManager.createSegments(apiKey, datasetId, documentId, request).block();
    }

    public Segment getSegmentBlocking(String apiKey, String datasetId, String documentId, String segmentId) {
        return segmentManager.getSegment(apiKey, datasetId, documentId, segmentId).block();
    }

    public ChildChunkListResponse listChildChunksBlocking(String apiKey, String datasetId, String documentId, String segmentId, ChildChunkListQuery query) {
        return segmentManager.listChildChunks(apiKey, datasetId, documentId, segmentId, query).block();
    }

    public ChildChunkResponse createChildChunkBlocking(String apiKey, String datasetId, String documentId, String segmentId, CreateChildChunkRequest request) {
        return segmentManager.createChildChunk(apiKey, datasetId, documentId, segmentId, request).block();
    }

    public ChildChunkResponse getChildChunkBlocking(String apiKey, String datasetId, String documentId, String segmentId, String childChunkId) {
        return segmentManager.getChildChunk(apiKey, datasetId, documentId, segmentId, childChunkId).block();
    }

    public ChildChunkResponse updateChildChunkBlocking(String apiKey, String datasetId, String documentId, String segmentId, String childChunkId, UpdateChildChunkRequest request) {
        return segmentManager.updateChildChunk(apiKey, datasetId, documentId, segmentId, childChunkId, request).block();
    }

    public void deleteChildChunkBlocking(String apiKey, String datasetId, String documentId, String segmentId, String childChunkId) {
        segmentManager.deleteChildChunk(apiKey, datasetId, documentId, segmentId, childChunkId).block();
    }
}
