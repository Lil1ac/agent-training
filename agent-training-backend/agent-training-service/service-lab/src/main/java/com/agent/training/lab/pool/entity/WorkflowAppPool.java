package com.agent.training.lab.pool.entity;

import com.agent.training.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 工作流 App 池：虚拟多租户用，按 app_mode 分类（工作流 / 聊天工作流），分配后同步草稿并执行，执行完毕释放回池。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("workflow_app_pool")
public class WorkflowAppPool extends BaseEntity {
    // id 继承自 BaseEntity（UUID），由数据库 DEFAULT gen_random_uuid() 生成
    // 不覆盖父类 @TableId，避免 MyBatis-Plus INSERT 时 id!=null 导致类型不匹配

    @TableField("app_id")
    private String appId;

    /** App 名称（由系统自动生成，如 App-workflow-pool-1） */
    @TableField("name")
    private String name;

    /** Dify App 模式：workflow（普通工作流）| advanced-chat（聊天工作流） */
    @TableField("app_mode")
    private String appMode;

    @TableField("status")
    private String status;

    @TableField("locked_at")
    private OffsetDateTime lockedAt;

    @TableField("locked_by_user_id")
    private UUID lockedByUserId;

    public static final String STATUS_IDLE = "idle";
    public static final String STATUS_BUSY = "busy";

    /** 普通工作流 */
    public static final String APP_MODE_WORKFLOW = "workflow";
    /** 聊天工作流 */
    public static final String APP_MODE_ADVANCED_CHAT = "advanced-chat";
}
