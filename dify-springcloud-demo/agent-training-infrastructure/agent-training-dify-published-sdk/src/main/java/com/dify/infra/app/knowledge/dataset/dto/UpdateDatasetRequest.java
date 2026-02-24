package com.dify.infra.app.knowledge.dataset.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

/**
 * 更新知识库请求（知识库 API）。
 * <p>
 * 对应 API：PATCH /v1/datasets/{dataset_id}。
 * </p>
 */
@Data
public class UpdateDatasetRequest {

    @JsonProperty("name")
    private String name;

    @JsonProperty("description")
    private String description;

    @JsonProperty("indexing_technique")
    private String indexingTechnique;

    @JsonProperty("permission")
    private String permission;

    @JsonProperty("embedding_model_provider")
    private String embeddingModelProvider;

    @JsonProperty("embedding_model")
    private String embeddingModel;

    @JsonProperty("retrieval_model")
    private RetrievalModel retrievalModel;

    @JsonProperty("partial_member_list")
    private List<PartialMember> partialMemberList;

    @JsonProperty("summary_index_setting")
    private SummaryIndexSetting summaryIndexSetting;

    @Data
    public static class PartialMember {
        @JsonProperty("user_id")
        private String userId;
    }
}
