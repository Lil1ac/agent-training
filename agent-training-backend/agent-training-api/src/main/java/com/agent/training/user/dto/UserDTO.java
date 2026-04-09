package com.agent.training.user.dto;

import lombok.Data;
import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
public class UserDTO implements Serializable {
    private UUID id;
    private String username;
    /** 敏感字段，仅在登录/注册时内部使用，DTO传输时不应暴露 */
    private String password;
    private String email;
    private String avatar;
    private String role;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    /** 外部SSO用户ID */
    private String externalId;
    /** 外部SSO类型 */
    private String externalType;
}
