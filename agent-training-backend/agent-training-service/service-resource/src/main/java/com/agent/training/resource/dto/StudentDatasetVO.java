package com.agent.training.resource.dto;

import lombok.Data;

import java.util.UUID;

@Data
public class StudentDatasetVO {
    /** 公开资料集 ID，与节点引用和访问授权使用同一个编号。 */
    private String id;
    private String name;
    private String description;
    private String visibility;
    /** 教师共享库的读者不能上传、修改或删除资料。 */
    private boolean manageable;
    private UUID sourceTaskId;
    private String indexingTechnique;
    private String syncStatus;
    private String syncError;
    private long generation;
    private boolean rebuilding;
    private int readyDocuments;
    private int totalDocuments;
}
