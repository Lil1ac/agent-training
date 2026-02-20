package com.agent.training.user.dto;

import lombok.Data;
import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
public class UserDTO implements Serializable {
    private UUID id;
    private String username;
    private String password;
    private String email;
    private String avatar;
    private String role;
    /**
     * 学生专属 Dify App ID（自由实验模式使用）。
     */
    private String difyAppId;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
