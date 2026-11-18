package com.agent.training.dify.dto;

/** 配置与本代副本进度一起返回，页面不需要了解 Dify 的内部编号。 */
public record KnowledgeSettingsView(KnowledgeDatasetSettings settings, long generation, boolean rebuilding,
                                    int totalDocuments, int readyDocuments, int failedDocuments) {}
