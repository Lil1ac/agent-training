package com.agent.training.user.controller;

import com.agent.training.user.dto.SsoLoginResponse;
import com.agent.training.user.dto.SsoPwdLoginRequest;
import com.agent.training.user.service.SsoLoginService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * ShuiShan SSO login controller.
 */
@Slf4j
@RestController
@RequestMapping("/api/sso")
@RequiredArgsConstructor
@Tag(name = "SSO登录", description = "山窗SSO登录")
public class SsoLoginController {

    private final SsoLoginService ssoLoginService;

    @Value("${shui-shan.frontend-url}")
    private String frontendUrl;

    /**
     * ShuiShan callback login.
     */
    @Operation(summary = "SSO回调登录")
    @GetMapping("/login")
    public void login(@RequestParam("token") String token, HttpServletResponse response) throws IOException {
        SsoLoginResponse loginResponse = ssoLoginService.loginByShuiShanToken(token);
        String redirectUrl = UriComponentsBuilder.fromUriString(frontendUrl)
                .path("/sso-callback")
                .queryParam("token", loginResponse.getToken())
                .build()
                .encode(StandardCharsets.UTF_8)
                .toUriString();

        response.sendRedirect(redirectUrl);
    }

    /**
     * ShuiShan username/password login.
     */
    @Operation(summary = "用户名密码登录")
    @PostMapping("/pwd-login")
    public SsoLoginResponse pwdLogin(@RequestBody @Valid SsoPwdLoginRequest request) {
        log.info("[SSO] Password login request, username={}", request.getUsername());
        return ssoLoginService.loginByPassword(request.getUsername(), request.getPassword());
    }
}
