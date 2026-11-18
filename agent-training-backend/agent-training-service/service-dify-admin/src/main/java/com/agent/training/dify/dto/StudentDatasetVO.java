package com.agent.training.dify.dto;

import lombok.Data;

import java.util.UUID;

@Data
public class StudentDatasetVO {
    /** 稳定公开编号：旧库保留原编号，新库由平台分配；运行副本编号不暴露给画布。 */
    private String id;
    private String name;
    private String description;
    private String visibility;
    /** 教师共享库的读者不能上传、修改或删除资料。 */
    private boolean manageable;
    private UUID sourceTaskId;
    private Integer documentCount;
    private Integer wordCount;
    private String syncStatus;
    private String syncError;
    private long generation;
    private boolean rebuilding;
    private int readyDocuments;
    private int totalDocuments;
}
