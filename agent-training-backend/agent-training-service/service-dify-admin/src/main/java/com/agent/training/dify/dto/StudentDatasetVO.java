package com.agent.training.dify.dto;

import lombok.Data;

import java.util.UUID;

@Data
public class StudentDatasetVO {
    /** 前端知识检索节点沿用 DatasetItem.id，此处直接放 Dify dataset_id。 */
    private String id;
    private String name;
    private String description;
    private String visibility;
    private UUID sourceTaskId;
    private Integer documentCount;
    private Integer wordCount;
}
