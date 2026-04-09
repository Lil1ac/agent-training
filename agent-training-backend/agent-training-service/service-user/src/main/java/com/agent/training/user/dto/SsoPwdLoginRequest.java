package com.agent.training.user.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 水杉账号密码登录请求
 */
@Data
public class SsoPwdLoginRequest {
    @NotBlank(message = "用户名不能为空")
    private String username;

    @NotBlank(message = "密码不能为空")
    private String password;
}