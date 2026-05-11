package com.agent.training.gateway.filter;

import com.agent.training.common.utils.JwtUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

/**
 * Gateway JWT 认证过滤器
 *
 * 流程：
 * 1. 从 Authorization: Bearer <token> 提取 token
 * 2. 验证 JWT 签名和过期时间
 * 3. 验证通过后，解析 userId/username/role 注入下游 headers
 * 4. 匿名接口（登录等）跳过验证
 */
@Slf4j
@Component
public class JwtAuthenticationFilter implements GlobalFilter, Ordered {

    private static final String AUTH_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String HEADER_USER_ID = "X-User-Id";
    private static final String HEADER_USER_NAME = "X-User-Name";
    private static final String HEADER_USER_ROLE = "X-User-Role";

    /**
     * 匿名路径列表，这些路径不需要 JWT 验证
     */
    private static final List<String> ANONYMOUS_PATHS = List.of(
            "/api/sso/",
            "/api/users/login",
            "/api/users/register",
            "/agent/api/sso/",
            "/agent/api/users/login",
            "/agent/api/users/register",
            "/agent/api/auth/refresh",
            "/actuator/",
            "/api/health/",
            "/error"
    );

    @Autowired
    private JwtUtils jwtUtils;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        // 匿名路径直接放行
        if (isAnonymousPath(path)) {
            return chain.filter(exchange);
        }

        // 从 Authorization header 提取 token
        String authHeader = request.getHeaders().getFirst(AUTH_HEADER);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            log.warn("[JWT] 缺少或格式错误的 Authorization header, path={}", path);
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }

        String token = authHeader.substring(BEARER_PREFIX.length());
        if (token.isBlank()) {
            log.warn("[JWT] Token 为空, path={}", path);
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }

        // 验证 JWT
        if (!jwtUtils.validateToken(token)) {
            log.warn("[JWT] Token 验证失败（签名错误或已过期）, path={}", path);
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }

        // 解析用户信息
        UUID userId = jwtUtils.getUserIdFromToken(token);
        String username = jwtUtils.getUsernameFromToken(token);
        String role = jwtUtils.getRoleFromToken(token);

        log.debug("[JWT] 认证成功, userId={}, username={}, role={}, path={}", userId, username, role, path);

        // 注入用户信息到下游 headers
        ServerHttpRequest modifiedRequest = request.mutate()
                .header(HEADER_USER_ID, userId.toString())
                .header(HEADER_USER_NAME, username != null ? username : "")
                .header(HEADER_USER_ROLE, role != null ? role : "")
                .build();

        return chain.filter(exchange.mutate().request(modifiedRequest).build());
    }

    private boolean isAnonymousPath(String path) {
        for (String anonymousPath : ANONYMOUS_PATHS) {
            if (path.startsWith(anonymousPath)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int getOrder() {
        // 优先级要高，在 StripPrefix 之前执行（StripPrefix=order=0，所以这里用-1）
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
