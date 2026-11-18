package com.agent.training.dify.entity;

import com.agent.training.common.entity.BaseEntity;
import com.agent.training.common.handler.MyUUIDTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.UUID;

/**
 * 平台学生与 Dify dataset 的归属关系，学生端只能操作自己的资料集或教师共享资料集。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("student_dataset")
@io.github.linpeilie.annotations.AutoMapper(target = com.dify.infra.app.knowledge.dataset.dto.Dataset.class,
        uses = com.agent.training.dify.knowledge.KnowledgeEpochMapping.class, reverseConvertGenerate = false)
public class StudentDataset extends BaseEntity {

    public static final String VISIBILITY_PRIVATE = "PRIVATE";
    public static final String VISIBILITY_TEACHER_SHARED = "TEACHER_SHARED";

    @TableField(value = "user_id", typeHandler = MyUUIDTypeHandler.class)
    private UUID userId;

    @TableField("dataset_id")
    @io.github.linpeilie.annotations.AutoMapping(target = "id")
    private String datasetId;

    @TableField("dataset_name")
    @io.github.linpeilie.annotations.AutoMapping(target = "name")
    private String datasetName;

    @TableField("description")
    private String description;

    @TableField(value = "source_task_id", typeHandler = MyUUIDTypeHandler.class)
    private UUID sourceTaskId;

    @TableField("visibility")
    private String visibility;

    @TableField(exist = false)
    private String syncStatus;
    @TableField(exist = false)
    private String syncError;
}
