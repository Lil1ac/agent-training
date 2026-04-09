package com.agent.training.user.service;

import com.agent.training.user.dto.SsoLoginResponse;

/**
 * 水杉SSO单点登录服务
 */
public interface SsoLoginService {
    /**
     * 水杉Token登录（水杉回调方式）
     * @param shuiShanToken 水杉平台访问令牌
     * @return 本地系统登录响应（含JWT token和用户信息）
     */
    SsoLoginResponse loginByShuiShanToken(String shuiShanToken);

    /**
     * 水杉账号密码登录
     * @param username 用户名
     * @param password 密码
     * @return 本地系统登录响应（含JWT token和用户信息）
     */
    SsoLoginResponse loginByPassword(String username, String password);
}