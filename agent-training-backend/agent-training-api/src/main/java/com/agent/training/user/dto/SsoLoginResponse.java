package com.agent.training.user.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SsoLoginResponse {
    private String token;
    private UUID userId;
    private String username;
    private String role;
    private String externalId;
    private String externalType;
}