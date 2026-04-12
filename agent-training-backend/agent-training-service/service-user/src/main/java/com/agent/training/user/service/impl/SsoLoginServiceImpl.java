package com.agent.training.user.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.user.dto.SsoLoginResponse;
import com.agent.training.user.entity.ShuiShanUserInfo;
import com.agent.training.user.entity.SysRole;
import com.agent.training.user.entity.User;
import com.agent.training.user.service.SsoLoginService;
import com.agent.training.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class SsoLoginServiceImpl implements SsoLoginService {

    private final WebClient shuiShanWebClient;
    private final UserService userService;
    private final JwtUtils jwtUtils;

    @Value("${shui-shan.frontend-url}")
    private String frontendUrl;

    private static final String SUCCESS_CODE = "20000";
    private static final String CLIENT_ID = "agent_app";

    @Override
    public SsoLoginResponse loginByShuiShanToken(String shuiShanToken) {
        // 1. 用 access_token 获取 app_token
        String appToken = getAppToken(shuiShanToken);

        // 2. 用 app_token 获取用户信息
        ShuiShanUserInfo userInfo = getUserInfoByAppToken(appToken);

        // 3. 获取或创建本地影子用户
        User localUser = userService.getOrCreateFederatedUser(userInfo);

        // 4. 生成并返回本地 JWT token对（payload含本地UUID）
        JwtUtils.TokenPair tokenPair = jwtUtils.generateTokenPair(
                localUser.getId(),
                localUser.getUsername(),
                localUser.getRole()
        );
        log.info("[SSO] 水杉登录成功, shuiShanUserId={}, username={}, localUserId={}",
                userInfo.getId(), userInfo.getUsername(), localUser.getId());
        return new SsoLoginResponse(
                tokenPair.accessToken(),
                tokenPair.refreshToken(),
                localUser.getId(),
                localUser.getUsername(),
                localUser.getRole(),
                localUser.getExternalId(),
                localUser.getExternalType()
        );
    }

    @Override
    public SsoLoginResponse loginByPassword(String username, String password) {
        // 1. 账号密码登录，获取 access_token
        String accessToken = doPasswordLogin(username, password);
        // 2. 后续流程同方式1
        return loginByShuiShanToken(accessToken);
    }

    /**
     * 账号密码登录
     */
    private String doPasswordLogin(String username, String password) {
        Map<String, String> body = new HashMap<>();
        body.put("username", username);
        body.put("password", password);

        String responseStr = shuiShanWebClient.post()
                .uri("/api/sys/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(String.class)
                .onErrorResume(e -> {
                    log.error("[SSO] 水杉账号密码登录请求失败: {}", e.getMessage());
                    return Mono.error(new BusinessException("登录失败，请稍后重试"));
                })
                .block();

        if (StrUtil.isBlank(responseStr)) {
            throw new BusinessException("登录失败，请稍后重试");
        }

        JSONObject result = JSONUtil.parseObj(responseStr);
        String respCode = result.getStr("respCode");
        String respMsg = result.getStr("respMsg");

        if (!SUCCESS_CODE.equals(respCode)) {
            throw new BusinessException(StrUtil.blankToDefault(respMsg, "账号或密码错误"));
        }

        JSONObject data = result.getJSONObject("data");
        if (data == null) {
            throw new BusinessException("登录失败，请稍后重试");
        }

        String accessToken = data.getStr("access_token");
        if (StrUtil.isBlank(accessToken)) {
            throw new BusinessException("登录失败，请稍后重试");
        }

        return accessToken;
    }

    /**
     * 用 access_token 获取 app_token
     */
    private String getAppToken(String accessToken) {
        Map<String, String> body = new HashMap<>();
        body.put("clientId", CLIENT_ID);
        
        String responseStr = shuiShanWebClient.post()
                .uri("/api/user/oauth/client")
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(String.class)
                .onErrorResume(e -> {
                    log.error("[SSO] 获取app_token请求失败: {}", e.getMessage());
                    return Mono.error(new BusinessException("获取访问令牌失败，请稍后重试"));
                })
                .block();

        if (StrUtil.isBlank(responseStr)) {
            throw new BusinessException("获取访问令牌失败，请稍后重试");
        }

        JSONObject result = JSONUtil.parseObj(responseStr);
        String respCode = result.getStr("respCode");

        if (!SUCCESS_CODE.equals(respCode)) {
            throw new BusinessException("获取访问令牌失败，请稍后重试");
        }

        JSONObject data = result.getJSONObject("data");
        if (data == null) {
            throw new BusinessException("获取访问令牌失败，请稍后重试");
        }

        return data.getStr("access_token");
    }

    /**
     * 用 access_token 获取用户信息
     */
    private ShuiShanUserInfo getUserInfoByAppToken(String appToken) {
        Map<String, String> body = new HashMap<>();
        body.put("appId", CLIENT_ID);
        body.put("accessToken", appToken);

        String responseStr = shuiShanWebClient.post()
                .uri("/api/user/oauth/info")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(String.class)
                .onErrorResume(e -> {
                    log.error("[SSO] 获取用户信息请求失败: {}", e.getMessage());
                    return Mono.error(new BusinessException("获取用户信息失败，请稍后重试"));
                })
                .block();

        if (StrUtil.isBlank(responseStr)) {
            throw new BusinessException("获取用户信息失败");
        }

        JSONObject result = JSONUtil.parseObj(responseStr);
        String respCode = result.getStr("respCode");

        if (!SUCCESS_CODE.equals(respCode)) {
            throw new BusinessException("获取用户信息失败");
        }

        // 用户信息在 data.data 里
        JSONObject data = result.getJSONObject("data");
        if (data == null) {
            throw new BusinessException("获取用户信息失败");
        }

        JSONObject userData = data.getJSONObject("data");
        if (userData == null) {
            throw new BusinessException("获取用户信息失败");
        }

        ShuiShanUserInfo userInfo = new ShuiShanUserInfo();
        userInfo.setId(userData.getStr("id"));
        userInfo.setUsername(userData.getStr("username"));
        userInfo.setRealName(userData.getStr("truename"));
        userInfo.setPhone(userData.getStr("phone"));
        userInfo.setEmail(userData.getStr("mail"));
        userInfo.setAvatar(userData.getStr("headImgUrl"));
        userInfo.setUserNumber(userData.getStr("userNumber"));
        userInfo.setType(userData.getStr("type"));
        userInfo.setMajor(userData.getStr("major"));

        // 解析 sysRoles
        JSONArray sysRolesArray = userData.getJSONArray("sysRoles");
        if (sysRolesArray != null) {
            List<SysRole> sysRoles = new ArrayList<>();
            for (Object item : sysRolesArray) {
                JSONObject roleObj = (JSONObject) item;
                SysRole role = new SysRole();
                role.setId(roleObj.getStr("id"));
                role.setCode(roleObj.getStr("code"));
                role.setName(roleObj.getStr("name"));
                sysRoles.add(role);
            }
            userInfo.setSysRoles(sysRoles);
        }

        return userInfo;
    }
}