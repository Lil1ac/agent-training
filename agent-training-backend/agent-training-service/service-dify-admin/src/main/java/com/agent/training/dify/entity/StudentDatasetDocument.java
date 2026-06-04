package com.agent.training.dify.entity;

import com.agent.training.common.entity.BaseEntity;
import com.agent.training.common.handler.MyUUIDTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.UUID;

/**
 * 学生上传到 Dify dataset 的文档记录，用 batch 查询 Dify 索引进度。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("student_dataset_document")
public class StudentDatasetDocument extends BaseEntity {

    @TableField(value = "user_id", typeHandler = MyUUIDTypeHandler.class)
    private UUID userId;

    @TableField("dataset_id")
    private String datasetId;

    @TableField("document_id")
    private String documentId;

    @TableField("batch")
    private String batch;

    @TableField("file_name")
    private String fileName;

    @TableField("indexing_status")
    private String indexingStatus;
}
