package com.agent.training.model.dto;

import java.util.UUID;

/** 绑定平台模型编号，同时固化运行端需要的非敏感模型标识。 */
public record PlatformModelBinding(UUID id, String type, String provider, String model, Long revision) {
    public PlatformModelBinding(UUID id, String type, String provider, String model) {
        this(id, type, provider, model, null);
    }
}
