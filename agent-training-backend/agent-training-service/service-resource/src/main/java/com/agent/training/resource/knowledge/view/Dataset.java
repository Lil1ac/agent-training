package com.agent.training.resource.knowledge.view;

import lombok.Data;

/** 仅返回平台维护的字段，不把归属、文件地址或内部索引信息带给调用方。 */
@Data
public class Dataset {
    private String id;
    private String name;
    private String description;
    private Long createdAt;
    private Long updatedAt;
}
