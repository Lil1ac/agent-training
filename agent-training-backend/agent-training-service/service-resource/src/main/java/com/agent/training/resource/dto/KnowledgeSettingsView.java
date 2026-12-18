package com.agent.training.resource.dto;

/** 返回资料库配置和当前索引进度。 */
public record KnowledgeSettingsView(KnowledgeDatasetSettings settings, long generation, boolean rebuilding,
                                    int totalDocuments, int readyDocuments, int failedDocuments) {}
