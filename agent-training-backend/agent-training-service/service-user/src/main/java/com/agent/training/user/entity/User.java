package com.agent.training.user.entity;

import com.agent.training.common.entity.BaseEntity;
import com.agent.training.common.handler.StringToJsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("users")
public class User extends BaseEntity {
    private String username;
    private String password;
    private String email;
    private String avatar;
    private String role;

    /**
     * 外部SSO用户ID，如水杉用户ID
     */
    private String externalId;

    /**
     * 外部SSO类型，如 shui_shan
     */
    private String externalType;

    /**
     * 外部SSO返回的原始用户信息（JSON字符串，存入JSONB）
     */
    @TableField(typeHandler = StringToJsonbTypeHandler.class)
    private String externalInfo;
}
