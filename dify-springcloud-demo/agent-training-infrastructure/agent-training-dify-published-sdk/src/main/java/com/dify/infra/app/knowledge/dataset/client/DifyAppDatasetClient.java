package com.dify.infra.app.knowledge.dataset.client;

import com.dify.infra.app.knowledge.dataset.dto.*;
import com.dify.infra.app.knowledge.dataset.manager.DifyAppDatasetManager;
import org.springframework.stereotype.Component;

/**
 * Dify 知识库（数据集）Client（service-api）。
 * <p>
 * 鉴权方式：{@code Authorization: Bearer {API_KEY}}。仅提供阻塞方法；需响应式时请直接注入 {@link DifyAppDatasetManager}。
 * </p>
 *
 * @see DifyAppDatasetManager
 */
@Component
public class DifyAppDatasetClient {

    private final DifyAppDatasetManager datasetManager;

    public DifyAppDatasetClient(DifyAppDatasetManager datasetManager) {
        this.datasetManager = datasetManager;
    }

    /** 获取知识库列表。对应 API：GET /v1/datasets。 */
    public DatasetListResponse listDatasetsBlocking(String apiKey, DatasetListQuery query) {
        return datasetManager.listDatasets(apiKey, query).block();
    }

    /** 创建空知识库。对应 API：POST /v1/datasets。 */
    public Dataset createDatasetBlocking(String apiKey, CreateDatasetRequest request) {
        return datasetManager.createDataset(apiKey, request).block();
    }

    /** 获取知识库详情。对应 API：GET /v1/datasets/{dataset_id}。 */
    public Dataset getDatasetBlocking(String apiKey, String datasetId) {
        return datasetManager.getDataset(apiKey, datasetId).block();
    }

    /** 更新知识库。对应 API：PATCH /v1/datasets/{dataset_id}。 */
    public Dataset updateDatasetBlocking(String apiKey, String datasetId, UpdateDatasetRequest request) {
        return datasetManager.updateDataset(apiKey, datasetId, request).block();
    }

    /** 删除知识库。对应 API：DELETE /v1/datasets/{dataset_id}。 */
    public void deleteDatasetBlocking(String apiKey, String datasetId) {
        datasetManager.deleteDataset(apiKey, datasetId).block();
    }

    /** 从知识库检索块。对应 API：POST /v1/datasets/{dataset_id}/retrieve。 */
    public RetrieveResponse retrieveBlocking(String apiKey, String datasetId, RetrieveRequest request) {
        return datasetManager.retrieve(apiKey, datasetId, request).block();
    }
}
