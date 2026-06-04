package com.dify.infra.app.knowledge.document.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 文档处理规则（知识库 API）。
 * <p>
 * 用于 create-by-text / create-by-file 的 process_rule。
 * </p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProcessRule {

    @JsonProperty("mode")
    private String mode; // automatic, custom, hierarchical

    @JsonProperty("rules")
    private ProcessRuleRules rules;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ProcessRuleRules {
        @JsonProperty("pre_processing_rules")
        private List<PreprocessingRule> preProcessingRules;
        @JsonProperty("segmentation")
        private SegmentationRule segmentation;
        @JsonProperty("parent_mode")
        private String parentMode;
        @JsonProperty("subchunk_segmentation")
        private SubChunkSegmentationRule subchunkSegmentation;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PreprocessingRule {
        @JsonProperty("id")
        private String id;
        @JsonProperty("enabled")
        private Boolean enabled;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SegmentationRule {
        @JsonProperty("separator")
        private String separator;
        @JsonProperty("max_tokens")
        private Integer maxTokens;
        @JsonProperty("chunk_overlap")
        private Integer chunkOverlap;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SubChunkSegmentationRule {
        @JsonProperty("separator")
        private String separator;
        @JsonProperty("max_tokens")
        private Integer maxTokens;
        @JsonProperty("chunk_overlap")
        private Integer chunkOverlap;
    }
}
