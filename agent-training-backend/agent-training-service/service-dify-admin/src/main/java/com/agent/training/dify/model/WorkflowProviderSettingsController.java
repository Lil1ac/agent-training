package com.agent.training.dify.model;

import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.constant.RoleConstants;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.common.model.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ExceptionHandler;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping({"/api/models/providers", "/api/lab/model-providers"})
@RequireAdmin
@RequiredArgsConstructor
public class WorkflowProviderSettingsController {
    private final PlatformModelRegistry registry;
    private final JwtUtils jwt;

    @GetMapping
    public PlatformModelRegistry.Settings list(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        requireAdmin(authorization);
        return registry.list();
    }

    @PostMapping("/discover")
    public void discover(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        requireAdmin(authorization);
        registry.discover();
    }

    @PostMapping("/{providerId}/credentials")
    public Map<String, UUID> create(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                       @PathVariable UUID providerId,
                       @RequestBody JsonNode request) {
        requireAdmin(authorization);
        return Map.of("id", registry.save(providerId, null, request));
    }

    @PutMapping("/{providerId}/credentials/{credentialId}")
    public void update(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                       @PathVariable UUID providerId, @PathVariable UUID credentialId, @RequestBody JsonNode request) {
        requireAdmin(authorization);
        registry.save(providerId, credentialId, request);
    }

    @PostMapping("/{providerId}/credentials/{credentialId}/activate")
    public void activate(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                         @PathVariable UUID providerId, @PathVariable UUID credentialId) {
        requireAdmin(authorization);
        registry.activate(providerId, credentialId);
    }

    @DeleteMapping("/{providerId}/credentials/{credentialId}")
    public void delete(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                       @PathVariable UUID providerId, @PathVariable UUID credentialId) {
        requireAdmin(authorization);
        registry.delete(providerId, credentialId);
    }

    @PostMapping("/{providerId}/sync")
    public void synchronize(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                            @PathVariable UUID providerId) {
        requireAdmin(authorization);
        registry.retry(providerId);
    }

    private void requireAdmin(String authorization) {
        String role = authorization != null && authorization.startsWith("Bearer ")
                ? jwt.getAccessTokenRole(authorization.substring("Bearer ".length())) : null;
        if (!RoleConstants.isAdmin(role)) {
            throw new BusinessException(403, "需要管理员权限");
        }
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> businessError(BusinessException ex) {
        ApiResponse<Void> body = ex.getErrorCode() == null ? ApiResponse.error(ex.getCode(), ex.getMessage())
                : ApiResponse.businessError(ex.getCode(), ex.getErrorCode(), ex.getMessage());
        // 保留真实 HTTP 状态，避免权限拒绝被网关/客户端当作成功；仍不记录敏感请求。
        int status = ex.getCode() >= 400 && ex.getCode() <= 599 ? ex.getCode() : 400;
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> credentialError(Exception ignored) {
        // JSON 解析异常可能含原始密钥，不能交给会记录异常详情的通用处理器。
        return ResponseEntity.internalServerError().body(ApiResponse.error(500, "模型配置操作失败，请检查请求格式和平台服务状态"));
    }
}
