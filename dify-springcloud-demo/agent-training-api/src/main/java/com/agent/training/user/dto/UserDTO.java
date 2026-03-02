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
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
