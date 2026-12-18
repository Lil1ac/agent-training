package com.agent.training.resource.entity;

import com.agent.training.common.entity.BaseEntity;
import com.agent.training.common.handler.MyUUIDTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.UUID;

/**
 * 资料集内的文档记录，索引任务按内容版本处理。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("student_dataset_document")
@io.github.linpeilie.annotations.AutoMapper(target = com.agent.training.resource.knowledge.view.Document.class,
        uses = com.agent.training.resource.knowledge.KnowledgeEpochMapping.class, reverseConvertGenerate = false)
public class StudentDatasetDocument extends BaseEntity {

    @TableField(value = "user_id", typeHandler = MyUUIDTypeHandler.class)
    private UUID userId;

    @TableField("dataset_id")
    private String datasetId;

    @TableField("document_id")
    @io.github.linpeilie.annotations.AutoMapping(target = "id")
    private String documentId;

    @TableField("file_name")
    @io.github.linpeilie.annotations.AutoMapping(target = "name")
    private String fileName;

    @TableField(exist = false)
    private String syncStatus;
    @TableField(exist = false)
    private String syncError;
}
