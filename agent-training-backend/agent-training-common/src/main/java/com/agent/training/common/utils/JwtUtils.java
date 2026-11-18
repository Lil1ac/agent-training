package com.agent.training.common.utils;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import java.util.Set;

/**
 * JWT token工具类
 * 用于生成和验证本地平台JWT token
 *
 * 双token机制：
 * - Access Token（访问令牌）：包含用户信息，15分钟有效期，用于API认证
 * - Refresh Token（刷新令牌）：仅包含用户ID，7天有效期，用于获取新的Access Token
 */
@Component
public class JwtUtils {

    /** Token类型声明 */
    private static final String TYPE_ACCESS = "access";
    private static final String TYPE_REFRESH = "refresh";
    private static final String TYPE_SERVICE = "service";
    private static final Set<String> SERVICES = Set.of("agent-service-user", "agent-service-task",
            "agent-service-lab", "agent-service-execution", "agent-service-dify-admin");

    private final SecretKey secretKey;
    private final long accessTokenValidityMs;
    private final long refreshTokenValidityMs;

    public JwtUtils(
            @Value("${jwt.secret:dev-secret-key-for-local-use-only-change-in-production-32chars}") String secret,
            @Value("${jwt.access-token-validity-ms:900000}") long accessTokenValidityMs,
            @Value("${jwt.refresh-token-validity-ms:604800000}") long refreshTokenValidityMs) {
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTokenValidityMs = accessTokenValidityMs;
        this.refreshTokenValidityMs = refreshTokenValidityMs;
    }

    /**
     * 生成Access Token（访问令牌）
     */
    public String generateAccessToken(UUID userId, String username, String role) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + accessTokenValidityMs);
        return Jwts.builder()
                .subject(userId.toString())
                .claim("username", username)
                .claim("role", role)
                .claim("type", TYPE_ACCESS)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(secretKey)
                .compact();
    }

    /**
     * 生成Refresh Token（刷新令牌）- 仅包含用户ID
     */
    public String generateRefreshToken(UUID userId) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + refreshTokenValidityMs);
        return Jwts.builder()
                .subject(userId.toString())
                .claim("type", TYPE_REFRESH)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(secretKey)
                .compact();
    }

    /**
     * 生成Token对（Access + Refresh）
     */
    public TokenPair generateTokenPair(UUID userId, String username, String role) {
        return new TokenPair(
                generateAccessToken(userId, username, role),
                generateRefreshToken(userId)
        );
    }

    /**
     * 解析token，获取用户ID
     */
    public UUID getUserIdFromToken(String token) {
        Claims claims = parseToken(token);
        return UUID.fromString(claims.getSubject());
    }

    /**
     * 解析token，获取用户名
     */
    public String getUsernameFromToken(String token) {
        Claims claims = parseToken(token);
        return claims.get("username", String.class);
    }

    /**
     * 解析token，获取角色
     */
    public String getRoleFromToken(String token) {
        Claims claims = parseToken(token);
        return claims.get("role", String.class);
    }

    /** 仅接受有效的访问令牌；刷新令牌不能授权业务操作。 */
    public String getAccessTokenRole(String token) {
        try {
            Claims claims = parseToken(token);
            return TYPE_ACCESS.equals(claims.get("type", String.class)) ? claims.get("role", String.class) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    /** 解析一次得到完整用户身份，拒绝刷新令牌、服务令牌及非法用户 ID。 */
    public AccessPrincipal getAccessPrincipal(String token) {
        try {
            Claims claims = parseToken(token);
            if (!TYPE_ACCESS.equals(claims.get("type", String.class))) return null;
            String role = claims.get("role", String.class);
            if (role == null || role.isBlank()) return null;
            return new AccessPrincipal(UUID.fromString(claims.getSubject()), claims.get("username", String.class), role);
        } catch (Exception ex) {
            return null;
        }
    }

    /** 内部调用复用平台签名配置，以独立令牌类型和短有效期隔离用户权限。 */
    public String generateServiceToken(String serviceName) {
        if (!SERVICES.contains(serviceName)) throw new IllegalArgumentException("Unknown service identity");
        Date now = new Date();
        return Jwts.builder().subject(serviceName).claim("type", TYPE_SERVICE)
                .claim("scope", "agent-training-internal").issuedAt(now)
                .expiration(new Date(now.getTime() + 60_000)).signWith(secretKey).compact();
    }

    public String getServiceName(String token) {
        try {
            Claims claims = parseToken(token);
            return TYPE_SERVICE.equals(claims.get("type", String.class))
                    && "agent-training-internal".equals(claims.get("scope", String.class))
                    && SERVICES.contains(claims.getSubject()) ? claims.getSubject() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    public record AccessPrincipal(UUID userId, String username, String role) {}

    /**
     * 验证token是否有效
     */
    public boolean validateToken(String token) {
        try {
            parseToken(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 验证Refresh Token是否有效（仅验证签名和过期，不验证类型）
     */
    public boolean validateRefreshToken(String token) {
        try {
            Claims claims = parseToken(token);
            return TYPE_REFRESH.equals(claims.get("type", String.class));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 获取Access Token剩余有效时间（毫秒），用于前端判断是否需要提前刷新
     */
    public long getAccessTokenRemainingMs(String token) {
        try {
            Claims claims = parseToken(token);
            Date expiry = claims.getExpiration();
            return Math.max(0, expiry.getTime() - System.currentTimeMillis());
        } catch (Exception e) {
            return 0;
        }
    }

    private Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * Token对，包含Access和Refresh Token
     */
    public record TokenPair(String accessToken, String refreshToken) {}
}
