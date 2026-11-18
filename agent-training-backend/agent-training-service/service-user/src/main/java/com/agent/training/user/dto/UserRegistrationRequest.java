package com.agent.training.user.dto;

import com.agent.training.user.entity.User;
import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 公开注册仅接收用户可自行设置的字段，不接受角色、ID 或 SSO 身份。 */
@Data
@AutoMapper(target = User.class)
public class UserRegistrationRequest {
    @NotBlank
    private String username;
    @NotBlank
    private String password;
    private String email;
    private String avatar;
}
