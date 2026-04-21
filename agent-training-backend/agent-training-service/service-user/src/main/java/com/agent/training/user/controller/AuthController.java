package com.agent.training.user.controller;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.common.utils.JwtUtils.TokenPair;
import com.agent.training.user.dto.SsoLoginResponse;
import com.agent.training.user.entity.User;
import com.agent.training.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * 认证相关接口
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "认证", description = "Token刷新")
public class AuthController {

    private final JwtUtils jwtUtils;
    private final UserService userService;

    /**
     * 刷新Access Token
     * 使用Refresh Token获取新的Access Token（同时颁发新的Refresh Token实现滚动刷新）
     */
    @Operation(summary = "刷新Access Token")
    @PostMapping("/refresh")
    public SsoLoginResponse refresh(@RequestBody RefreshRequest request) {
        String refreshToken = request.refreshToken();
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BusinessException("invalid_request", "refreshToken不能为空");
        }

        // 验证Refresh Token
        if (!jwtUtils.validateRefreshToken(refreshToken)) {
            throw new BusinessException("invalid_token", "refreshToken无效或已过期，请重新登录");
        }

        // 解析用户ID
        UUID userId = jwtUtils.getUserIdFromToken(refreshToken);

        // 从数据库查询最新用户信息（username/role可能已变更）
        User user = userService.getById(userId);
        if (user == null) {
            throw new BusinessException("invalid_token", "用户不存在，请重新登录");
        }

        // 生成新Token对（滚动刷新）
        TokenPair newTokenPair = jwtUtils.generateTokenPair(userId, user.getUsername(), user.getRole());

        log.info("[Auth] Token刷新成功, userId={}, username={}", userId, user.getUsername());

        return new SsoLoginResponse(
                newTokenPair.accessToken(),
                newTokenPair.refreshToken(),
                userId,
                user.getUsername(),
                user.getRole(),
                user.getExternalId(),
                user.getExternalType()
        );
    }

    public record RefreshRequest(String refreshToken) {}
}
