package com.dify.infra.console.manager;

import com.dify.infra.console.api.DifyAuthFeign;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Dify认证管理器，负责登录Dify并缓存认证信息
 */
@Slf4j
@Component
public class DifyAuthManager {

    private static final String REDIS_KEY_AUTH_COOKIE = "dify:auth:cookie";
    private static final String REDIS_KEY_AUTH_CSRF_TOKEN = "dify:auth:csrf_token";
    private static final long AUTH_EXPIRE_TIME = 24 * 60 * 60; // 24小时

    @Autowired
    private DifyAuthFeign difyAuthFeign;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Value("${dify.auth.email}")
    private String difyEmail;

    @Value("${dify.auth.password}")
    private String difyPassword;

    /**
     * 获取认证Cookie
     * @return 认证Cookie
     */
    public String getAuthCookie() {
        // 先从Redis获取
        String cookie = stringRedisTemplate.opsForValue().get(REDIS_KEY_AUTH_COOKIE);
        
        // 如果Redis中没有，尝试登录
        if (cookie == null || cookie.isEmpty()) {
            synchronized (this) {
                // 双重检查
                cookie = stringRedisTemplate.opsForValue().get(REDIS_KEY_AUTH_COOKIE);
                if (cookie == null || cookie.isEmpty()) {
                    loginAndCacheAuthInfo();
                    cookie = stringRedisTemplate.opsForValue().get(REDIS_KEY_AUTH_COOKIE);
                }
            }
        }
        return cookie;
    }

    /**
     * 获取CSRF Token
     * @return CSRF Token
     */
    public String getCsrfToken() {
        // 先从Redis获取
        String csrfToken = stringRedisTemplate.opsForValue().get(REDIS_KEY_AUTH_CSRF_TOKEN);
        
        // 如果Redis中没有，尝试登录
        if (csrfToken == null || csrfToken.isEmpty()) {
            synchronized (this) {
                // 双重检查
                csrfToken = stringRedisTemplate.opsForValue().get(REDIS_KEY_AUTH_CSRF_TOKEN);
                if (csrfToken == null || csrfToken.isEmpty()) {
                    loginAndCacheAuthInfo();
                    csrfToken = stringRedisTemplate.opsForValue().get(REDIS_KEY_AUTH_CSRF_TOKEN);
                }
            }
        }
        return csrfToken;
    }

    /**
     * 登录Dify并缓存认证信息
     */
    private void loginAndCacheAuthInfo() {
        log.info("开始登录Dify...");
        try {
            // 构造登录请求
            Map<String, Object> loginRequest = Map.of(
                    "email", difyEmail,
                    "password", difyPassword
            );

            // 发送登录请求
            // 直接返回 Response 对象，方便获取 Headers
            feign.Response response = difyAuthFeign.login(loginRequest);
            
            // 详细日志记录，帮助调试
            log.debug("Dify登录响应状态码: {}", response.status());
            log.debug("Dify登录响应头: {}", response.headers());

            // 提取Cookie和CSRF Token
            java.util.Collection<String> cookies = response.headers().get("set-cookie");
            String cookie = cookies != null && !cookies.isEmpty() ? String.join("; ", cookies) : null;
            String csrfToken = extractCsrfTokenFromCookie(cookie);

            // 从 Body 中提取 CSRF Token (备选)
            // 注意：读取 Body 需要小心，只能读一次，且需要处理流
            String bodyStr = "";
            try (java.io.InputStream inputStream = response.body().asInputStream()) {
                if (inputStream != null) {
                    bodyStr = new String(inputStream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    // 简单的字符串查找，避免引入额外的 JSON 库依赖导致复杂化
                    if (csrfToken == null && bodyStr.contains("csrf_token")) {
                        // 这里只是简单的日志，真正的提取逻辑比较复杂，且通常 Cookie 中会有
                        log.info("尝试从 Body 中寻找 CSRF Token...");
                    }
                }
            }
            
            log.debug("Dify登录响应体: {}", bodyStr);

            if (cookie != null && csrfToken != null) {
                // 缓存到Redis
                stringRedisTemplate.opsForValue().set(REDIS_KEY_AUTH_COOKIE, cookie, AUTH_EXPIRE_TIME, TimeUnit.SECONDS);
                stringRedisTemplate.opsForValue().set(REDIS_KEY_AUTH_CSRF_TOKEN, csrfToken, AUTH_EXPIRE_TIME, TimeUnit.SECONDS);
                log.info("Dify登录成功，认证信息已缓存");
            } else {
                log.error("登录响应Cookie: {}", cookie);
                throw new RuntimeException("Failed to get auth info from Dify login response");
            }
        } catch (Exception e) {
            log.error("Dify登录失败: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to login to Dify", e);
        }
    }

    /**
     * 从Cookie中提取CSRF Token
     * @param cookie Cookie字符串
     * @return CSRF Token
     */
    private String extractCsrfTokenFromCookie(String cookie) {
        if (cookie == null || cookie.isEmpty()) {
            log.debug("Cookie为null或空，无法提取CSRF Token");
            return null;
        }

        log.debug("尝试从Cookie中提取CSRF Token: {}", cookie);
        
        // 支持多种CSRF Token名称
        String[] csrfTokenNames = {"XSRF-TOKEN=", "csrf_token=", "csrf=", "token="};
        
        // 分割Cookie字符串
        String[] cookieParts = cookie.split("; ");
        for (String part : cookieParts) {
            // 尝试匹配所有可能的CSRF Token名称
            for (String tokenName : csrfTokenNames) {
                if (part.startsWith(tokenName)) {
                    String csrfToken = part.substring(tokenName.length());
                    log.info("从Cookie中提取到CSRF Token: {}", csrfToken);
                    return csrfToken;
                }
            }
        }
        
        log.error("无法从Cookie中提取CSRF Token，尝试了以下名称: {}", String.join(", ", csrfTokenNames));
        return null;
    }

    /**
     * 检查认证信息是否有效
     * @return 是否有效
     */
    public boolean isAuthValid() {
        String cookie = getAuthCookie();
        String csrfToken = getCsrfToken();
        return cookie != null && !cookie.isEmpty() && csrfToken != null && !csrfToken.isEmpty();
    }

    /**
     * 强制刷新认证信息
     */
    public void refreshAuth() {
        synchronized (this) {
            loginAndCacheAuthInfo();
        }
    }

    /**
     * 检查并获取有效的认证信息
     * @return 认证信息是否有效
     */
    public boolean getValidAuthInfo() {
        try {
            // 先检查Redis中是否存在认证信息
            if (!isAuthValid()) {
                // 如果不存在，尝试登录获取新的认证信息
                synchronized (this) {
                    // 双重检查锁定
                    if (!isAuthValid()) {
                        loginAndCacheAuthInfo();
                    }
                }
            }
            return true;
        } catch (Exception e) {
            log.error("获取有效认证信息失败: {}", e.getMessage(), e);
            return false;
        }
    }
    
    /**
     * 处理认证过期（由ErrorDecoder调用）
     */
    public void handleAuthExpired() {
        log.info("收到认证过期通知，正在刷新认证信息...");
        refreshAuth();
    }
}
