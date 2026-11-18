package com.agent.training.lab.common.runtime;

import com.agent.training.common.constant.RoleConstants;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.common.utils.JwtUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.actuate.endpoint.web.annotation.RestControllerEndpoint;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;

@Component
@RestControllerEndpoint(id = "workflowruns", enableByDefault = false)
@RequiredArgsConstructor
public class WorkflowRunEndpoint {
    private final WorkflowRunMetrics metrics;
    private final JwtUtils jwt;

    @GetMapping
    public ResponseEntity<ApiResponse<WorkflowRunMetrics.Snapshot>> snapshot(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        // 独立管理上下文不经过业务路径的身份拦截器，每次读取都验证访问令牌。
        var principal = authorization != null && authorization.startsWith("Bearer ")
                ? jwt.getAccessPrincipal(authorization.substring(7)) : null;
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();
        }
        if (!RoleConstants.isAdmin(principal.role())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).cacheControl(CacheControl.noStore()).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(metrics.snapshot()));
    }
}
