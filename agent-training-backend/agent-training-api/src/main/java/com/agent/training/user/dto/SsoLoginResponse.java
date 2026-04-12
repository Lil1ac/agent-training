package com.agent.training.user.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SsoLoginResponse {
    /** Access Token，15分钟有效期 */
    private String token;
    /** Refresh Token，7天有效期 */
    private String refreshToken;
    private UUID userId;
    private String username;
    private String role;
    private String externalId;
    private String externalType;
}