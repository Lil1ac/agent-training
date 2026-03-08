package com.agent.training.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@TableName("audit_log")
public class AuditLog implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 操作人 userId */
    private UUID operatorId;
    /** 操作类型：update_user_role, publish_task, unpublish_task, export_report 等 */
    private String action;
    /** 目标 id（如用户 id、任务 id） */
    private String targetId;
    /** 请求摘要（可选） */
    private String summary;
    /** 客户端 IP（可选） */
    private String ip;

    private OffsetDateTime createdAt;
}
