package com.agent.training.resource.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** 运行前批量授权；userId 由已认证的 Lab 请求确定。 */
public record KnowledgeAccessRequest(@NotNull UUID userId, @NotNull @Size(max = 500) List<String> datasetIds) {}
