package com.agent.training.common.interceptor;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

/** 公共业务入口只接受用户访问令牌；内部入口只接受短期服务令牌。 */
public class RequestAuthenticationInterceptor implements HandlerInterceptor {
    private static final Set<String> ANONYMOUS = Set.of(
            "POST /api/users/login", "POST /api/users/register", "POST /api/auth/refresh",
            "GET /api/sso/login", "POST /api/sso/pwd-login");
    private final JwtUtils jwt;

    public RequestAuthenticationInterceptor(JwtUtils jwt) {
        this.jwt = jwt;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (ANONYMOUS.contains(request.getMethod() + " " + path)) return true;
        String authorization = request.getHeader("Authorization");
        String token = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7) : null;
        RequestIdentity identity;
        if (path.startsWith("/internal/")) {
            String service = jwt.getServiceName(token);
            if (service == null) throw new BusinessException(401, "需要有效的服务身份");
            identity = new RequestIdentity(null, null, service);
        } else {
            var principal = jwt.getAccessPrincipal(token);
            if (principal == null) throw new BusinessException(401, "登录已失效，请重新登录");
            identity = new RequestIdentity(principal.userId(), principal.role(), null);
            // 保留现有网关头协议，但直连服务也不能用伪造的身份头替换 JWT 身份。
            verifyHeader(request, "X-User-Id", principal.userId().toString());
            verifyHeader(request, "X-User-Role", principal.role());
        }
        request.setAttribute(RequestIdentity.ATTRIBUTE, identity);
        return true;
    }

    private void verifyHeader(HttpServletRequest request, String name, String expected) {
        var values = request.getHeaders(name);
        while (values.hasMoreElements()) {
            if (!values.nextElement().equals(expected)) {
                throw new BusinessException(403, "请求身份与访问令牌不一致");
            }
        }
    }
}
